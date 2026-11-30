package at.mci.inphase.reminders;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;

public class RemindersTest {

    @Test
    public void reminderLaterToday_waitsUntilThen() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 30, 7, 30);
        assertEquals(Duration.ofMinutes(90), Reminders.delayUntil(LocalTime.of(9, 0), now));
    }

    @Test
    public void reminderTimePassed_isTomorrow() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 30, 21, 0);
        assertEquals(Duration.ofHours(12), Reminders.delayUntil(LocalTime.of(9, 0), now));
    }

    @Test
    public void exactlyAtReminderTime_isTomorrow() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 30, 18, 0);
        assertEquals(Duration.ofDays(1), Reminders.delayUntil(LocalTime.of(18, 0), now));
    }
}
