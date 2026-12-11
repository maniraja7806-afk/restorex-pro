package com.restorexpro.storage;

public enum DestinationType {
    INTERNAL_DRIVE("Internal Drive"),
    EXTERNAL_USB("External USB Drive"),
    SECONDARY_PARTITION("Secondary Partition"),
    USER_FOLDER("User Selected Folder"),
    NETWORK_SHARE("Network Share (UNC)");

    private final String displayName;

    DestinationType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
