package de.radioplus.app;

import android.service.notification.NotificationListenerService;

/**
 * Optional Android permission for MediaSessionManager. No notification contents are
 * read, stored, forwarded or processed; only the selected app's media session is used.
 */
public final class MediaAccessService extends NotificationListenerService {}
