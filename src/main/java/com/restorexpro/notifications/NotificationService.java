package com.restorexpro.notifications;

import com.restorexpro.database.NotificationRepository;
import com.restorexpro.settings.AppSettings;
import com.restorexpro.settings.SettingsService;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Manages persisted notifications and notifies UI listeners on new events.
 */
public class NotificationService {

    private final NotificationRepository repository;
    private final SettingsService settingsService;
    private final List<Consumer<AppNotification>> listeners = new CopyOnWriteArrayList<>();

    public NotificationService(NotificationRepository repository, SettingsService settingsService) {
        this.repository = repository;
        this.settingsService = settingsService;
    }

    public void addListener(Consumer<AppNotification> listener) {
        listeners.add(listener);
    }

    public void notify(NotificationType type, NotificationSeverity severity, String title, String message) {
        AppSettings settings = settingsService.getSettings();
        if (!settings.isNotificationsEnabled()) {
            return;
        }
        if (severity == NotificationSeverity.SUCCESS && !settings.isNotifyOnSuccess()) {
            return;
        }
        if ((severity == NotificationSeverity.WARNING || severity == NotificationSeverity.ERROR)
                && !settings.isNotifyOnWarningsAndErrors()) {
            return;
        }
        AppNotification notification = new AppNotification(type, severity, title, message);
        repository.save(notification);
        for (Consumer<AppNotification> listener : listeners) {
            listener.accept(notification);
        }
    }

    public List<AppNotification> getRecent(int limit) {
        return repository.findAll(limit);
    }

    public void acknowledge(String id) {
        repository.acknowledge(id);
    }

    public void acknowledgeAll() {
        repository.acknowledgeAll();
    }

    public int countUnread() {
        return repository.countUnread();
    }
}
