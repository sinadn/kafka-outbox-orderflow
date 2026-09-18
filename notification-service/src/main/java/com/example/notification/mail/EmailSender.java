package com.example.notification.mail;

import java.util.UUID;

public interface EmailSender {
    void send(UUID notificationId, String recipient, String subject, String body);
}
