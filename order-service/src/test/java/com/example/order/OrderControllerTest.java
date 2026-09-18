package com.example.order;

import com.example.order.controller.*;
import com.example.order.exception.OrderNotFoundException;
import com.example.order.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(OrderController.class)
class OrderControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean OrderService service;

    @Test
    void invalidRequestReturnsFieldErrorsAndNeverCreatesOrder() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("""
                {"customerEmail":"invalid","productName":"","quantity":0,"unitPrice":-1,"currency":"usd"}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.customerEmail").exists())
                .andExpect(jsonPath("$.errors.quantity").exists());
        verifyNoInteractions(service);
    }

    @Test
    void creationReturnsLocation() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.create(any())).thenReturn(new OrderResponse(id, "user@example.com", "Book", 2,
                new BigDecimal("10.00"), new BigDecimal("20.00"), "USD", Instant.now()));
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("""
                {"customerEmail":"user@example.com","productName":"Book","quantity":2,"unitPrice":10,"currency":"USD"}
                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/orders/" + id));
    }

    @Test
    void malformedJsonAndInvalidUuidReturn400() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/orders/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void fractionalQuantityIsRejectedInsteadOfSilentlyTruncated() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("""
                {"customerEmail":"user@example.com","productName":"Book","quantity":1.5,"unitPrice":10,"currency":"USD"}
                """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void missingOrderReturns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.get(id)).thenThrow(new OrderNotFoundException(id));
        mvc.perform(get("/api/orders/" + id)).andExpect(status().isNotFound());
    }
}
