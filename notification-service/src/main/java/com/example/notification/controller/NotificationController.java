package com.example.notification.controller;

import com.example.notification.service.NotificationService;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService service;

    public NotificationController(NotificationService service) { this.service = service; }

    @GetMapping("/{id}")
    public NotificationResponse get(@PathVariable UUID id) { return service.get(id); }

    @GetMapping("/by-order/{orderId}")
    public NotificationResponse byOrder(@PathVariable UUID orderId) { return service.getByOrder(orderId); }

    @PostMapping("/{id}/retry")
    public NotificationResponse retry(@PathVariable UUID id) { return service.retry(id); }
}
