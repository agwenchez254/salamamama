package app.hms.maternalcare.internal.domain;

import java.time.Duration;
import java.time.Instant;

/** Postpartum check-in schedule: due offset from delivery and the grace window before a visit counts as overdue. */
public enum PostpartumType {
    H24(Duration.ofHours(24), Duration.ofHours(12)),
    H72(Duration.ofHours(72), Duration.ofHours(24)),
    W2(Duration.ofDays(14), Duration.ofDays(3)),
    W6(Duration.ofDays(42), Duration.ofDays(7));

    private final Duration offset;
    private final Duration grace;

    PostpartumType(Duration offset, Duration grace) { this.offset = offset; this.grace = grace; }

    public Instant dueAt(Instant deliveredAt) { return deliveredAt.plus(offset); }
    public Instant windowEnd(Instant deliveredAt) { return deliveredAt.plus(offset).plus(grace); }
    /** After this long past the window the visit is recorded as MISSED (it can still be completed late). */
    public Instant missedAfter(Instant deliveredAt) { return windowEnd(deliveredAt).plus(Duration.ofDays(14)); }
}
