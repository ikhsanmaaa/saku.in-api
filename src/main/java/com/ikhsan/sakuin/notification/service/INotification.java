package com.ikhsan.sakuin.notification.service;

import java.util.List;
import java.util.UUID;

import com.ikhsan.sakuin.notification.dto.res.NotificationResponse;

public interface INotification {

    List<NotificationResponse> getMyNotifications(UUID userId);

    NotificationResponse markAsRead(UUID userId, UUID notificationId);
}
