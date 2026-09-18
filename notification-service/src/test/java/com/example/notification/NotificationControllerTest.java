package com.example.notification;

import com.example.notification.controller.NotificationController;
import com.example.notification.exception.*;
import com.example.notification.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(NotificationController.class)
class NotificationControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean NotificationService service;

    @Test
    void notYetRegisteredOrderReturns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.getByOrder(id)).thenThrow(new NotificationNotFoundException(id));
        mvc.perform(get("/api/notifications/by-order/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void retryOfSentEmailReturns409() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.retry(id)).thenThrow(new NotificationStateException("Only FAILED notifications can be retried"));
        mvc.perform(post("/api/notifications/" + id + "/retry"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only FAILED notifications can be retried"));
    }

    @Test
    void invalidIdReturns400() throws Exception {
        mvc.perform(get("/api/notifications/invalid")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
