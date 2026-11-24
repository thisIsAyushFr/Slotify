import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class Slot {
    public static final int PERIODS_PER_DAY = 8;
    private static final LocalTime FIRST_START = LocalTime.of(9, 0);

    private final Day day;
    private final int period; // 1..8

    public Slot(Day day, int period) {
        if (period < 1 || period > PERIODS_PER_DAY) {
            throw new IllegalArgumentException("Period must be 1-" + PERIODS_PER_DAY);
        }
        this.day = day;
        this.period = period;
    }

    public Day getDay() { return day; }
    public int getPeriod() { return period; }

    public LocalTime getStartTime() { return FIRST_START.plusHours(period - 1); }
    public LocalTime getEndTime() { return getStartTime().plusHours(1); }

    public static List<Slot> allSlots() {
        List<Slot> slots = new ArrayList<>();
        for (Day d : Day.values()) {
            for (int p = 1; p <= PERIODS_PER_DAY; p++) {
                slots.add(new Slot(d, p));
            }
        }
        return slots;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Slot)) return false;
        Slot other = (Slot) o;
        return day == other.day && period == other.period;
    }

    @Override
    public int hashCode() {
        return Objects.hash(day, period);
    }

    @Override
    public String toString() {
        return day + " P" + period + " (" + getStartTime() + "-" + getEndTime() + ")";
    }
}
