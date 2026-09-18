package com.example.order;

import com.example.order.outbox.OutboxRelay;
import com.example.order.outbox.OutboxSchedule;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedDelayTask;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class OutboxScheduleTest {
    private final OutboxRelay relay = mock(OutboxRelay.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingEnabled.class, OutboxSchedule.class)
            .withBean(OutboxRelay.class, () -> relay);

    @Test
    void scheduledAnnotationRunsBoundedBatchWithConfiguredDelay() {
        when(relay.publishNext()).thenReturn(true);
        runner.withPropertyValues("app.outbox.poll-delay-ms=3600000", "app.outbox.batch-size=3")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    verify(relay, timeout(5000).times(3)).publishNext();
                    var tasks = context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks();
                    assertThat(tasks).hasSize(1);
                    assertThat(((FixedDelayTask) tasks.iterator().next().getTask()).getIntervalDuration())
                            .isEqualTo(Duration.ofHours(1));
                });
    }

    @Test
    void disabledOutboxDoesNotScheduleOrPublish() {
        runner.withPropertyValues("app.outbox.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(OutboxSchedule.class);
            assertThat(context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks()).isEmpty();
            verifyNoInteractions(relay);
        });
    }

    @Test
    void stopsWhenThereIsNoMoreWork() {
        when(relay.publishNext()).thenReturn(true, false);
        new OutboxSchedule(relay, 20).scheduleOutboxTask();
        verify(relay, times(2)).publishNext();
    }

    @Test
    void interruptionPreventsProcessingTheNextRow() {
        when(relay.publishNext()).thenAnswer(invocation -> {
            Thread.currentThread().interrupt();
            return true;
        });
        try {
            new OutboxSchedule(relay, 20).scheduleOutboxTask();
            verify(relay).publishNext();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    static class SchedulingEnabled { }
}
