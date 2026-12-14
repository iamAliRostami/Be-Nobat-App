namespace BeNobat.Web.Domain;

/// <summary>یک بازه‌ی ساعتی در یک روز (ساعت دیواری شعبه). پایانِ «پایان روز» با <see cref="AvailabilityResolver.EndOfDay"/> نشان داده می‌شود.</summary>
public readonly record struct TimeInterval(TimeOnly Start, TimeOnly End)
{
    public bool Overlaps(TimeInterval other) => Start < other.End && other.Start < End;
}

/// <summary>
/// منطق خالص و قابل‌تست «چه ساعت‌هایی قابل رزرو است». قواعد:
/// <list type="number">
/// <item>سطح قاعده: ۰ = مخصوص همان ارائه‌دهنده، ۱ = مخصوص شعبه، ۲ = کل کسب‌وکار.</item>
/// <item>بازه‌های «قابل رزرو» از اختصاصی‌ترین سطحی که برنامه‌ی هفتگی یا بازه‌ی تاریخ‌دار همان روز دارد گرفته می‌شود.
///       داخل یک سطح، اگر برای همان تاریخ قاعده‌ی تاریخ‌دار هست، فقط همان‌ها معتبرند (استثنا روی برنامه‌ی هفتگی)،
///       وگرنه برنامه‌ی هفتگی همان روز هفته.</item>
/// <item>روز بدون برنامه در یک برنامه‌ی هفتگی تعطیل است. اگر هیچ برنامه‌ای تعریف نشده، ساعت کاری عمومی شعبه استفاده می‌شود.</item>
/// <item>بازه‌های «مسدود» از همه‌ی سطوح از نتیجه کم می‌شوند (تعطیلی، مرخصی، استراحت).</item>
/// </list>
/// </summary>
public static class AvailabilityResolver
{
    /// <summary>نشانگر «تا پایان روز» (۲۴:۰۰). مقدار ۲۳:۵۹:۵۹ عمداً انتخاب شده تا بعد از ذخیره در ستون time پستگرس هم سالم بماند.</summary>
    public static readonly TimeOnly EndOfDay = new(23, 59, 59);

    public static bool IsEndOfDay(TimeOnly value) => value >= EndOfDay;

    public static bool AppliesOn(AvailabilityRule rule, DateOnly date) =>
        rule.EffectiveDate is DateOnly effective ? effective == date : rule.DayOfWeek == date.DayOfWeek;

    public static IReadOnlyList<TimeInterval> Resolve(
        IEnumerable<AvailabilityRule> rules, DateOnly date, Guid branchId, Guid resourceId, int openHour, int closeHour)
    {
        var scoped = rules
            .Where(r => r.DeletedAt is null && r.StartsAt < r.EndsAt &&
                        ((r.ResourceId == resourceId && (r.BranchId is null || r.BranchId == branchId)) ||
                         (r.ResourceId is null && (r.BranchId == branchId || r.BranchId is null))))
            .ToList();
        var applicable = scoped.Where(r => AppliesOn(r, date)).ToList();

        var open = new List<TimeInterval>();
        var hasSchedule = false;
        for (var level = 0; level <= 2; level++)
        {
            var atLevel = applicable.Where(r => r.IsAvailable && LevelOf(r, resourceId) == level).ToList();
            var dated = atLevel.Where(r => r.EffectiveDate is not null).ToList();
            // A weekly schedule defines offdays too. Dated exceptions at another date do not.
            var recurring = scoped.Any(r => r.IsAvailable && r.EffectiveDate is null && LevelOf(r, resourceId) == level);
            if (atLevel.Count == 0 && !recurring) continue;
            hasSchedule = true;
            var chosen = dated.Count > 0 ? dated : atLevel.Where(r => r.EffectiveDate is null).ToList();
            open.AddRange(chosen.Select(r => new TimeInterval(r.StartsAt, r.EndsAt)));
            break;
        }

        if (!hasSchedule)
        {
            open.Add(DefaultHours(openHour, closeHour));
        }

        var blocks = applicable
            .Where(r => !r.IsAvailable && (r.EffectiveDate is not null ||
                !applicable.Any(d => d.EffectiveDate is not null && LevelOf(d, resourceId) == LevelOf(r, resourceId))))
            .Select(r => new TimeInterval(r.StartsAt, r.EndsAt))
            .ToList();

        return Merge(Subtract(Merge(open), blocks));
    }

    public static TimeInterval DefaultHours(int openHour, int closeHour)
    {
        var start = new TimeOnly(Math.Clamp(openHour, 0, 23), 0);
        var end = closeHour >= 24 ? EndOfDay : new TimeOnly(Math.Clamp(closeHour, 1, 23), 0);
        return new TimeInterval(start, end);
    }

    private static int LevelOf(AvailabilityRule rule, Guid resourceId) =>
        rule.ResourceId == resourceId ? 0 : rule.BranchId is not null ? 1 : 2;

    public readonly record struct CalendarGridSlot(TimeOnly Time, bool IsActive);

    public static IReadOnlyList<TimeInterval> MergeIntervals(IEnumerable<TimeInterval> intervals) => Merge(intervals);

    /// <summary>
    /// اسلات‌های ۳۰ دقیقه‌ای تقویم مدیریت را بر اساس بازه‌های فعال روز (از اولین تا آخرین بازه، با علامت‌گذاری بازه‌های بسته به صورت غیرفعال)
    /// و نوبت‌های ثبت‌شده (حتی اگر خارج از بازه باشند) می‌سازد.
    /// </summary>
    public static List<CalendarGridSlot> GridSlots(
        IEnumerable<TimeInterval> activeIntervals,
        IEnumerable<TimeOnly> appointmentLocalStarts,
        int stepMinutes = 30)
    {
        var step = Math.Clamp(stepMinutes, 5, 60);
        var ranges = Merge(activeIntervals)
            .Select(i => (
                Start: i.Start.Hour * 60 + i.Start.Minute,
                End: IsEndOfDay(i.End) ? 1440 : i.End.Hour * 60 + i.End.Minute + (i.End.Second > 0 ? 1 : 0)))
            .Where(r => r.Start < r.End)
            .ToList();

        var appointmentBuckets = appointmentLocalStarts
            .Select(t => ((t.Hour * 60 + t.Minute) / step) * step)
            .ToHashSet();

        if (ranges.Count == 0 && appointmentBuckets.Count == 0)
            return [];

        var slots = new List<CalendarGridSlot>();
        if (ranges.Count == 0)
        {
            foreach (var bucket in appointmentBuckets.OrderBy(x => x))
            {
                slots.Add(new CalendarGridSlot(new TimeOnly(bucket / 60, bucket % 60), false));
            }
            return slots;
        }

        var minActiveStart = (ranges[0].Start / step) * step;
        var maxActiveEnd = ranges[^1].End;
        var minSpan = appointmentBuckets.Count > 0 ? Math.Min(minActiveStart, appointmentBuckets.Min()) : minActiveStart;
        var maxSpan = appointmentBuckets.Count > 0 ? Math.Max(maxActiveEnd, appointmentBuckets.Max() + step) : maxActiveEnd;

        for (var startMin = minSpan; startMin < 1440; startMin += step)
        {
            var endMin = Math.Min(1440, startMin + step);
            var inActive = ranges.Any(r => startMin < r.End && endMin > r.Start);
            var hasAppt = appointmentBuckets.Contains(startMin);
            if (!inActive && !hasAppt && startMin >= maxSpan) break;
            if (inActive || hasAppt || (startMin >= minActiveStart && startMin < maxActiveEnd))
            {
                slots.Add(new CalendarGridSlot(new TimeOnly(startMin / 60, startMin % 60), inActive));
            }
        }
        return slots;
    }

    /// <summary>
    /// اسلات‌های تقویم مدیریت را با در نظر گرفتن پایان نوبت‌های فعال می‌سازد تا پس از پایان هر نوبت
    /// (مثلاً نوبت ۲۰ دقیقه‌ای)، اسلات بعدی بلافاصله از زمان پایان همان نوبت شروع شود.
    /// </summary>
    public static List<CalendarGridSlot> GridSlots(
        IEnumerable<TimeInterval> activeIntervals,
        IEnumerable<(TimeOnly Start, TimeOnly End)> activeAppointments,
        IEnumerable<TimeOnly> allAppointmentStarts,
        int stepMinutes = 30)
    {
        var step = Math.Clamp(stepMinutes, 5, 60);
        var ranges = Merge(activeIntervals)
            .Select(i => (
                Start: i.Start.Hour * 60 + i.Start.Minute,
                End: IsEndOfDay(i.End) ? 1440 : i.End.Hour * 60 + i.End.Minute + (i.End.Second > 0 ? 1 : 0)))
            .Where(r => r.Start < r.End)
            .ToList();

        var activeSpans = activeAppointments
            .Select(a => (
                Start: a.Start.Hour * 60 + a.Start.Minute,
                End: IsEndOfDay(a.End) ? 1440 : a.End.Hour * 60 + a.End.Minute))
            .Where(a => a.Start < a.End)
            .OrderBy(a => a.Start)
            .ToList();

        var allStarts = allAppointmentStarts
            .Select(t => t.Hour * 60 + t.Minute)
            .OrderBy(x => x)
            .ToList();

        if (ranges.Count == 0 && allStarts.Count == 0)
            return [];

        if (ranges.Count == 0)
        {
            var offdayBuckets = allStarts.Select(m => (m / step) * step).Distinct().OrderBy(x => x);
            return offdayBuckets.Select(b => new CalendarGridSlot(new TimeOnly(b / 60, b % 60), false)).ToList();
        }

        var minActiveStart = (ranges[0].Start / step) * step;
        var maxActiveEnd = ranges[^1].End;
        var minApptStart = allStarts.Count > 0 ? (allStarts[0] / step) * step : minActiveStart;
        var maxApptEnd = activeSpans.Count > 0
            ? activeSpans.Max(a => a.End)
            : (allStarts.Count > 0 ? allStarts[^1] + step : maxActiveEnd);

        var minSpan = Math.Min(minActiveStart, minApptStart);
        var maxSpan = Math.Max(maxActiveEnd, maxApptEnd);

        var slots = new List<CalendarGridSlot>();
        var startMin = minSpan;
        while (startMin < 1440)
        {
            var overlapping = activeSpans.Where(a => a.Start <= startMin && a.End > startMin).ToList();
            int nextMin;
            if (overlapping.Count > 0)
            {
                nextMin = Math.Min(1440, Math.Max(startMin + 1, overlapping.Max(a => a.End)));
            }
            else
            {
                var upcoming = activeSpans.FirstOrDefault(a => a.Start > startMin && a.Start < startMin + step);
                nextMin = upcoming.Start > startMin ? upcoming.Start : Math.Min(1440, startMin + step);
            }

            var endMin = Math.Min(1440, nextMin);
            var inActive = ranges.Any(r => startMin < r.End && endMin > r.Start);
            var hasAppt = overlapping.Count > 0 || allStarts.Any(s => s >= startMin && s < endMin);
            if (!inActive && !hasAppt && startMin >= maxSpan) break;
            if (inActive || hasAppt || (startMin >= minActiveStart && startMin < maxActiveEnd))
            {
                slots.Add(new CalendarGridSlot(new TimeOnly(startMin / 60, startMin % 60), inActive));
            }
            if (nextMin <= startMin) break;
            startMin = nextMin;
        }
        return slots;
    }

    /// <summary>
    /// فاصله‌های بسته بین اولین و آخرین زمانِ روز را به صورت اسلات غیرفعال پر می‌کند.
    /// </summary>
    public static List<SlotInfo> FillInactiveGaps(IReadOnlyList<SlotInfo> slots, TimeSpan duration, int stepMinutes = 30)
    {
        if (slots.Count <= 1) return slots.ToList();
        var step = Math.Max(5, stepMinutes);
        var ordered = slots.OrderBy(s => s.StartsAt).ToList();
        var result = new List<SlotInfo> { ordered[0] };
        for (var i = 1; i < ordered.Count; i++)
        {
            var prev = ordered[i - 1];
            var next = ordered[i];
            if (!string.Equals(prev.Status, "Booked", StringComparison.Ordinal))
            {
                var cursor = prev.StartsAt.AddMinutes(step);
                while (cursor < next.StartsAt)
                {
                    result.Add(new SlotInfo(cursor, cursor + duration, false, "Inactive"));
                    cursor = cursor.AddMinutes(step);
                }
            }
            result.Add(next);
        }
        return result;
    }

    private static List<TimeInterval> Merge(IEnumerable<TimeInterval> intervals)
    {
        var result = new List<TimeInterval>();
        foreach (var interval in intervals.Where(x => x.Start < x.End).OrderBy(x => x.Start))
        {
            if (result.Count == 0 || result[^1].End < interval.Start) result.Add(interval);
            else if (interval.End > result[^1].End) result[^1] = new TimeInterval(result[^1].Start, interval.End);
        }
        return result;
    }

    private static List<TimeInterval> Subtract(List<TimeInterval> source, List<TimeInterval> blocks)
    {
        var result = source;
        foreach (var block in blocks)
        {
            var next = new List<TimeInterval>();
            foreach (var item in result)
            {
                if (!item.Overlaps(block))
                {
                    next.Add(item);
                    continue;
                }

                if (item.Start < block.Start) next.Add(new TimeInterval(item.Start, block.Start));
                if (block.End < item.End) next.Add(new TimeInterval(block.End, item.End));
            }

            result = next;
        }

        return result;
    }

    public readonly record struct SlotInfo(DateTimeOffset StartsAt, DateTimeOffset EndsAt, bool IsAvailable, string Status);

    /// <summary>
    /// تمام بازه‌های زمانی روز کاری اعم از بازه‌های خالی و بازه‌های رزروشده/غیرقابل‌رزرو را تولید می‌کند.
    /// </summary>
    public static List<SlotInfo> AllSlots(
        IEnumerable<TimeInterval> intervals,
        DateOnly date,
        string? zoneId,
        TimeSpan duration,
        int stepMinutes,
        IEnumerable<(DateTimeOffset Start, DateTimeOffset End)> busy,
        DateTimeOffset nowUtc)
    {
        if (duration <= TimeSpan.Zero || duration > TimeSpan.FromDays(1)) return [];
        var busyList = busy.ToList();
        var step = Math.Max(5, stepMinutes);
        var seen = new HashSet<DateTimeOffset>();
        var result = new List<SlotInfo>();
        var merged = Merge(intervals);
        var zone = BranchClock.Zone(zoneId);
        var openUtc = UtcIntervals(merged, date, zone);

        foreach (var interval in merged)
        {
            var from = date.ToDateTime(interval.Start, DateTimeKind.Unspecified);
            var to = IsEndOfDay(interval.End) ? date.AddDays(1).ToDateTime(TimeOnly.MinValue) : date.ToDateTime(interval.End);

            var local = from;
            while (local < to)
            {
                DateTimeOffset? nextLocalAdvanceUtc = null;
                foreach (var start in BranchClock.LocalInstants(local, zone))
                {
                    if (!seen.Add(start)) continue;
                    var end = start + duration;
                    if (!openUtc.Any(x => x.Start <= start && end <= x.End)) continue;
                    var overlapping = busyList.Where(b => BookingPolicy.Overlaps(start, end, b.Start, b.End)).ToList();
                    var startsInsideBooking = overlapping.Any(b => b.Start <= start && b.End > start);
                    var isTooSoon = !BookingPolicy.IsBookable(start, nowUtc);
                    var isAvailable = overlapping.Count == 0 && !isTooSoon;
                    var status = startsInsideBooking ? "Booked" : overlapping.Count > 0 || isTooSoon ? "Unavailable" : "Available";
                    result.Add(new SlotInfo(start, end, isAvailable, status));
                    if (startsInsideBooking)
                    {
                        var maxEnd = overlapping.Where(b => b.Start <= start && b.End > start).Max(b => b.End);
                        if (nextLocalAdvanceUtc is null || maxEnd > nextLocalAdvanceUtc.Value)
                            nextLocalAdvanceUtc = maxEnd;
                    }
                    else
                    {
                        var stepLimit = start.AddMinutes(step);
                        var upcoming = overlapping
                            .Where(b => b.Start > start && b.Start < stepLimit)
                            .Select(b => b.Start)
                            .DefaultIfEmpty()
                            .Min();
                        if (upcoming != default && (nextLocalAdvanceUtc is null || upcoming < nextLocalAdvanceUtc.Value))
                            nextLocalAdvanceUtc = upcoming;
                    }
                }

                if (nextLocalAdvanceUtc is DateTimeOffset busyEndUtc)
                {
                    var busyEndLocal = TimeZoneInfo.ConvertTime(busyEndUtc, zone).DateTime;
                    local = busyEndLocal > local ? busyEndLocal : local.AddMinutes(step);
                }
                else
                {
                    local = local.AddMinutes(step);
                }
            }
        }

        return result.OrderBy(x => x.StartsAt).ToList();
    }

    /// <summary>
    /// از بازه‌های ساعتی، زمان‌های شروع قابل رزرو را می‌سازد. همه‌ی خروجی‌ها UTC هستند.
    /// </summary>
    public static List<DateTimeOffset> Slots(
        IEnumerable<TimeInterval> intervals,
        DateOnly date,
        string? zoneId,
        TimeSpan duration,
        int stepMinutes,
        IEnumerable<(DateTimeOffset Start, DateTimeOffset End)> busy,
        DateTimeOffset nowUtc)
    {
        if (duration <= TimeSpan.Zero || duration > TimeSpan.FromDays(1)) return [];
        var busyList = busy.ToList();
        var step = Math.Max(5, stepMinutes);
        var result = new SortedSet<DateTimeOffset>();
        var merged = Merge(intervals);
        var zone = BranchClock.Zone(zoneId);
        var openUtc = UtcIntervals(merged, date, zone);

        foreach (var interval in merged)
        {
            var from = date.ToDateTime(interval.Start, DateTimeKind.Unspecified);
            var to = IsEndOfDay(interval.End) ? date.AddDays(1).ToDateTime(TimeOnly.MinValue) : date.ToDateTime(interval.End);

            // Iterate wall-clock starts: skip the spring gap and offer both occurrences of a repeated hour.
            var local = from;
            while (local < to)
            {
                DateTimeOffset? nextLocalAdvanceUtc = null;
                foreach (var start in BranchClock.LocalInstants(local, zone))
                {
                    var end = start + duration;
                    if (!openUtc.Any(x => x.Start <= start && end <= x.End)) continue;
                    var overlapping = busyList.Where(b => BookingPolicy.Overlaps(start, end, b.Start, b.End)).ToList();
                    if (overlapping.Count > 0)
                    {
                        var maxEnd = overlapping.Max(b => b.End);
                        if (nextLocalAdvanceUtc is null || maxEnd > nextLocalAdvanceUtc.Value)
                            nextLocalAdvanceUtc = maxEnd;
                        continue;
                    }
                    if (!BookingPolicy.IsBookable(start, nowUtc)) continue;
                    result.Add(start);
                }

                if (nextLocalAdvanceUtc is DateTimeOffset busyEndUtc)
                {
                    var busyEndLocal = TimeZoneInfo.ConvertTime(busyEndUtc, zone).DateTime;
                    local = busyEndLocal > local ? busyEndLocal : local.AddMinutes(step);
                }
                else
                {
                    local = local.AddMinutes(step);
                }
            }
        }

        return result.ToList();
    }

    /// <summary>
    /// شروع‌هایی که خدمت دقیقاً در فاصله‌ی خالی جا نمی‌شود ولی با «تحمل زمانی» (حداکثر
    /// <see cref="BookingPolicy.OverrunToleranceMinutes"/> دقیقه) جا می‌شود. مقدار هر کلید، دقیقه‌ی اضافه است.
    /// شروع‌های کاملاً جاشونده (<paramref name="strict"/>) در نتیجه نمی‌آیند.
    /// </summary>
    public static Dictionary<DateTimeOffset, int> FlexibleSlots(
        IEnumerable<TimeInterval> intervals,
        DateOnly date,
        string? zoneId,
        TimeSpan duration,
        int stepMinutes,
        IEnumerable<(DateTimeOffset Start, DateTimeOffset End)> busy,
        DateTimeOffset nowUtc,
        IEnumerable<DateTimeOffset> strict)
    {
        var result = new Dictionary<DateTimeOffset, int>();
        if (duration < TimeSpan.FromMinutes(BookingPolicy.MinDurationForOverrunMinutes)) return result;
        var intervalList = intervals.ToList();
        var busyList = busy.ToList();
        var taken = new HashSet<DateTimeOffset>(strict);
        for (var overrun = BookingPolicy.OverrunStepMinutes; overrun <= BookingPolicy.OverrunToleranceMinutes; overrun += BookingPolicy.OverrunStepMinutes)
        {
            foreach (var start in Slots(intervalList, date, zoneId, duration - TimeSpan.FromMinutes(overrun), stepMinutes, busyList, nowUtc))
            {
                if (taken.Add(start)) result[start] = overrun;
            }
        }

        return result;
    }

    private static List<(DateTimeOffset Start, DateTimeOffset End)> UtcIntervals(
        IEnumerable<TimeInterval> intervals, DateOnly date, TimeZoneInfo zone)
    {
        var (dayStart, dayEnd) = BranchClock.DayWindow(date, zone);
        var segments = new List<(DateTimeOffset Start, DateTimeOffset End, TimeSpan Offset)>();
        var segmentStart = dayStart;
        var cursor = dayStart;
        var offset = zone.GetUtcOffset(cursor);
        while (cursor < dayEnd)
        {
            var probe = cursor.AddMinutes(30) < dayEnd ? cursor.AddMinutes(30) : dayEnd;
            if (zone.GetUtcOffset(probe.AddTicks(-1)) != offset)
            {
                var low = cursor.UtcTicks;
                var high = probe.UtcTicks;
                while (high - low > 1)
                {
                    var middle = low + (high - low) / 2;
                    if (zone.GetUtcOffset(new DateTimeOffset(middle, TimeSpan.Zero)) == offset) low = middle;
                    else high = middle;
                }
                var transition = new DateTimeOffset(high, TimeSpan.Zero);
                segments.Add((segmentStart, transition, offset));
                segmentStart = transition;
                offset = zone.GetUtcOffset(transition);
            }
            cursor = probe;
            // Handle a transition exactly at a sampling boundary.
            if (cursor < dayEnd && zone.GetUtcOffset(cursor) != offset)
            {
                segments.Add((segmentStart, cursor, offset));
                segmentStart = cursor;
                offset = zone.GetUtcOffset(cursor);
            }
        }
        if (segmentStart < dayEnd) segments.Add((segmentStart, dayEnd, offset));
        var pieces = new List<(DateTimeOffset Start, DateTimeOffset End)>();
        foreach (var segment in segments)
        foreach (var interval in intervals)
        {
            var from = new DateTimeOffset(date.ToDateTime(interval.Start), segment.Offset).ToUniversalTime();
            var toLocal = IsEndOfDay(interval.End) ? date.AddDays(1).ToDateTime(TimeOnly.MinValue) : date.ToDateTime(interval.End);
            var to = new DateTimeOffset(toLocal, segment.Offset).ToUniversalTime();
            var start = from > segment.Start ? from : segment.Start;
            var end = to < segment.End ? to : segment.End;
            if (start < end) pieces.Add((start, end));
        }
        var result = new List<(DateTimeOffset Start, DateTimeOffset End)>();
        foreach (var piece in pieces.OrderBy(x => x.Start))
        {
            if (result.Count == 0 || result[^1].End < piece.Start) result.Add(piece);
            else if (piece.End > result[^1].End) result[^1] = (result[^1].Start, piece.End);
        }
        return result;
    }
}
