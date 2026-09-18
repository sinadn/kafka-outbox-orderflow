package com.example.notification;

import com.example.notification.mail.EmailDeliveryService;
import com.example.notification.mail.EmailSchedule;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedDelayTask;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailScheduleTest {
    private final EmailDeliveryService delivery = mock(EmailDeliveryService.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingEnabled.class, EmailSchedule.class)
            .withBean(EmailDeliveryService.class, () -> delivery);

    @Test
    void scheduledAnnotationRunsBoundedBatchWithConfiguredDelay() {
        when(delivery.deliverNext()).thenReturn(true);
        runner.withPropertyValues("app.email.poll-delay-ms=3600000", "app.email.batch-size=3")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    verify(delivery, timeout(5000).times(3)).deliverNext();
                    var tasks = context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks();
                    assertThat(tasks).hasSize(1);
                    assertThat(((FixedDelayTask) tasks.iterator().next().getTask()).getIntervalDuration())
                            .isEqualTo(Duration.ofHours(1));
                });
    }

    @Test
    void disabledEmailDoesNotScheduleOrSend() {
        runner.withPropertyValues("app.email.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(EmailSchedule.class);
            assertThat(context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks()).isEmpty();
            verifyNoInteractions(delivery);
        });
    }

    @Test
    void stopsWhenThereIsNoMoreWork() {
        when(delivery.deliverNext()).thenReturn(true, false);
        new EmailSchedule(delivery, 20).scheduleEmailTask();
        verify(delivery, times(2)).deliverNext();
    }

    @Test
    void interruptionPreventsProcessingTheNextEmail() {
        when(delivery.deliverNext()).thenAnswer(invocation -> {
            Thread.currentThread().interrupt();
            return true;
        });
        try {
            new EmailSchedule(delivery, 20).scheduleEmailTask();
            verify(delivery).deliverNext();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    static class SchedulingEnabled { }
}
