package com.restorexpro.encryption;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Authenticated streaming encryption using PBKDF2WithHmacSHA256 and chunked AES-256-GCM.
 * Uses only standard Java JCA cryptographic primitives without custom algorithms.
 */
public class EncryptionService {

    private static final byte[] MAGIC = "RXPROENC".getBytes(StandardCharsets.US_ASCII);
    private static final int FORMAT_VERSION = 1;
    private static final int PBKDF2_ITERATIONS = 120_000;
    private static final int KEY_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final int NONCE_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int CHUNK_SIZE = 1024 * 1024; // 1 MiB streaming chunks

    private final SecureRandom secureRandom = new SecureRandom();

    public record EncryptionMetadata(String saltBase64, String nonceBase64) {
    }

    public record PasswordVerifier(String saltBase64, String verifierBase64) {
    }

    public PasswordVerifier createPasswordVerifier(char[] password) {
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("Password must not be empty");
        }
        byte[] salt = randomBytes(SALT_BYTES);
        try {
            byte[] key = deriveKey(password, salt, PBKDF2_ITERATIONS);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key);
            Arrays.fill(key, (byte) 0);
            return new PasswordVerifier(
                    Base64.getEncoder().encodeToString(salt),
                    Base64.getEncoder().encodeToString(digest)
            );
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed creating password verifier", ex);
        }
    }

    public boolean verifyPassword(char[] password, String saltBase64, String verifierBase64) {
        if (password == null || password.length == 0 || saltBase64 == null || verifierBase64 == null) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(saltBase64);
            byte[] expected = Base64.getDecoder().decode(verifierBase64);
            byte[] key = deriveKey(password, salt, PBKDF2_ITERATIONS);
            byte[] actual = MessageDigest.getInstance("SHA-256").digest(key);
            Arrays.fill(key, (byte) 0);
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception ex) {
            return false;
        }
    }

    public EncryptionMetadata encryptFile(Path plainInput, Path encryptedOutput, char[] password) throws IOException {
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("Encryption password is required");
        }
        byte[] salt = randomBytes(SALT_BYTES);
        byte[] baseNonce = randomBytes(NONCE_BYTES);
        byte[] keyBytes = null;
        try {
            keyBytes = deriveKey(password, salt, PBKDF2_ITERATIONS);
            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");

            try (InputStream rawIn = new BufferedInputStream(Files.newInputStream(plainInput));
                 DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(encryptedOutput)))) {

                out.write(MAGIC);
                out.writeInt(FORMAT_VERSION);
                out.writeInt(PBKDF2_ITERATIONS);
                out.writeInt(salt.length);
                out.write(salt);
                out.writeInt(baseNonce.length);
                out.write(baseNonce);

                byte[] buffer = new byte[CHUNK_SIZE];
                long chunkIndex = 0;
                int bytesRead = readFullyUpTo(rawIn, buffer);
                if (bytesRead <= 0) {
                    // Empty input: write one final empty authenticated chunk
                    writeEncryptedChunk(out, keySpec, baseNonce, 0, true, new byte[0], 0);
                } else {
                    while (bytesRead > 0) {
                        byte[] nextBuffer = new byte[CHUNK_SIZE];
                        int nextRead = readFullyUpTo(rawIn, nextBuffer);
                        boolean isFinal = nextRead <= 0;
                        writeEncryptedChunk(out, keySpec, baseNonce, chunkIndex, isFinal, buffer, bytesRead);
                        chunkIndex++;
                        buffer = nextBuffer;
                        bytesRead = nextRead;
                    }
                }
                out.flush();
            }

            return new EncryptionMetadata(
                    Base64.getEncoder().encodeToString(salt),
                    Base64.getEncoder().encodeToString(baseNonce)
            );
        } catch (GeneralSecurityException ex) {
            throw new IOException("Encryption failed: " + ex.getMessage(), ex);
        } finally {
            if (keyBytes != null) {
                Arrays.fill(keyBytes, (byte) 0);
            }
        }
    }

    public void decryptFile(Path encryptedInput, Path plainOutput, char[] password) throws IOException {
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("Decryption password is required");
        }
        byte[] keyBytes = null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(encryptedInput)));
             OutputStream out = new BufferedOutputStream(Files.newOutputStream(plainOutput))) {

            byte[] magic = new byte[MAGIC.length];
            in.readFully(magic);
            if (!Arrays.equals(MAGIC, magic)) {
                throw new IOException("Invalid encrypted backup header");
            }
            int version = in.readInt();
            if (version != FORMAT_VERSION) {
                throw new IOException("Unsupported encrypted backup version: " + version);
            }
            int iterations = in.readInt();
            int saltLen = in.readInt();
            if (saltLen < 8 || saltLen > 128) {
                throw new IOException("Invalid salt length");
            }
            byte[] salt = new byte[saltLen];
            in.readFully(salt);

            int nonceLen = in.readInt();
            if (nonceLen != NONCE_BYTES) {
                throw new IOException("Invalid nonce length");
            }
            byte[] baseNonce = new byte[nonceLen];
            in.readFully(baseNonce);

            keyBytes = deriveKey(password, salt, iterations);
            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");

            long chunkIndex = 0;
            boolean seenFinal = false;
            while (!seenFinal) {
                int cipherLen;
                try {
                    cipherLen = in.readInt();
                } catch (EOFException eof) {
                    throw new IOException("Encrypted archive truncated before final authenticated chunk", eof);
                }
                byte flagByte = in.readByte();
                boolean isFinal = flagByte == 1;
                if (cipherLen <= 0 || cipherLen > CHUNK_SIZE + 64) {
                    throw new IOException("Corrupted encrypted chunk length: " + cipherLen);
                }
                byte[] cipherBytes = new byte[cipherLen];
                in.readFully(cipherBytes);

                byte[] chunkNonce = deriveChunkNonce(baseNonce, chunkIndex);
                byte[] aad = buildAad(chunkIndex, isFinal);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(GCM_TAG_BITS, chunkNonce));
                cipher.updateAAD(aad);
                byte[] plain = cipher.doFinal(cipherBytes);
                if (plain.length > 0) {
                    out.write(plain);
                }
                seenFinal = isFinal;
                chunkIndex++;
            }
            out.flush();
        } catch (GeneralSecurityException ex) {
            throw new IOException("Decryption failed (wrong password or corrupted archive): " + ex.getMessage(), ex);
        } finally {
            if (keyBytes != null) {
                Arrays.fill(keyBytes, (byte) 0);
            }
        }
    }

    private void writeEncryptedChunk(DataOutputStream out, SecretKeySpec keySpec, byte[] baseNonce,
                                     long chunkIndex, boolean isFinal, byte[] plain, int len)
            throws GeneralSecurityException, IOException {
        byte[] chunkNonce = deriveChunkNonce(baseNonce, chunkIndex);
        byte[] aad = buildAad(chunkIndex, isFinal);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(GCM_TAG_BITS, chunkNonce));
        cipher.updateAAD(aad);
        byte[] cipherText = cipher.doFinal(plain, 0, len);
        out.writeInt(cipherText.length);
        out.writeByte(isFinal ? 1 : 0);
        out.write(cipherText);
    }

    private int readFullyUpTo(InputStream in, byte[] buf) throws IOException {
        int total = 0;
        while (total < buf.length) {
            int n = in.read(buf, total, buf.length - total);
            if (n < 0) {
                break;
            }
            total += n;
        }
        return total;
    }

    private byte[] deriveKey(char[] password, byte[] salt, int iterations) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_BITS);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private byte[] deriveChunkNonce(byte[] baseNonce, long chunkIndex) {
        byte[] nonce = Arrays.copyOf(baseNonce, baseNonce.length);
        ByteBuffer buf = ByteBuffer.allocate(8);
        buf.putLong(chunkIndex);
        byte[] idxBytes = buf.array();
        for (int i = 0; i < 8; i++) {
            nonce[nonce.length - 8 + i] ^= idxBytes[i];
        }
        return nonce;
    }

    private byte[] buildAad(long chunkIndex, boolean isFinal) {
        ByteBuffer buf = ByteBuffer.allocate(9);
        buf.putLong(chunkIndex);
        buf.put((byte) (isFinal ? 1 : 0));
        return buf.array();
    }

    private byte[] randomBytes(int len) {
        byte[] b = new byte[len];
        secureRandom.nextBytes(b);
        return b;
    }
}
