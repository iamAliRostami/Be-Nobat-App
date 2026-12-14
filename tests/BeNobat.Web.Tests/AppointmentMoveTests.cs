using System.Reflection;
using BeNobat.Web.Application;
using BeNobat.Web.Components.Pages;
using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace BeNobat.Web.Tests;

public sealed class AppointmentMoveTests
{
    private const BindingFlags PrivateInstance = BindingFlags.Instance | BindingFlags.NonPublic;

    [Fact]
    public void IsMoveSameAsCurrent_and_IsMoveSlotCurrent_identify_current_slot_and_date()
    {
        var date = new DateOnly(2026, 12, 12);
        var zoneId = "Asia/Tehran";
        var startUtc = BranchClock.FromLocal(date, new TimeOnly(8, 30), zoneId).ToUniversalTime();
        var appt = CreateAppointment(startUtc, startUtc.AddMinutes(30), zoneId);

        var component = new AdminCalendar();
        Set(component, "MovingAppointment", appt);
        Set(component, "MoveTargetDate", date);
        Set(component, "MoveTargetTime", new TimeOnly(8, 30));

        Assert.True(GetBool(component, "IsMoveSameAsCurrent"));
        Assert.True(InvokeBool(component, "IsMoveSlotCurrent", new TimeOnly(8, 30)));
        Assert.False(InvokeBool(component, "IsMoveSlotCurrent", new TimeOnly(8, 0)));
        Assert.False(InvokeBool(component, "IsMoveSlotCurrent", new TimeOnly(9, 0)));

        // Different time on same date
        Set(component, "MoveTargetTime", new TimeOnly(8, 0));
        Assert.False(GetBool(component, "IsMoveSameAsCurrent"));
        Assert.True(InvokeBool(component, "IsMoveSlotCurrent", new TimeOnly(8, 30)));

        // Different date
        Set(component, "MoveTargetDate", date.AddDays(1));
        Set(component, "MoveTargetTime", new TimeOnly(8, 30));
        Assert.False(GetBool(component, "IsMoveSameAsCurrent"));
        Assert.False(InvokeBool(component, "IsMoveSlotCurrent", new TimeOnly(8, 30)));
    }

    [Fact]
    public void UpdateMoveConflicts_returns_empty_when_target_is_current_time_even_if_another_appointment_overlaps()
    {
        var date = new DateOnly(2026, 12, 12);
        var zoneId = "Asia/Tehran";
        var startUtc = BranchClock.FromLocal(date, new TimeOnly(9, 0), zoneId).ToUniversalTime();
        var appt = CreateAppointment(startUtc, startUtc.AddMinutes(30), zoneId);
        var otherSameSlot = new MoveCalendarRow(Guid.NewGuid(), startUtc, startUtc.AddMinutes(30), "مشتری دیگر", null, zoneId);

        var component = new AdminCalendar();
        Set(component, "MovingAppointment", appt);
        Set(component, "MoveTargetDate", date);
        Set(component, "MoveTargetTime", new TimeOnly(9, 0));
        Set(component, "MoveDayAppointments", new List<MoveCalendarRow> { otherSameSlot });

        Invoke(component, "UpdateMoveConflicts");

        var conflicts = GetList<MoveCalendarRow>(component, "MoveConflictingAppointments");
        Assert.Empty(conflicts);
    }

    [Fact]
    public void UpdateMoveConflicts_detects_conflict_only_when_moving_to_another_occupied_time()
    {
        var date = new DateOnly(2026, 12, 12);
        var zoneId = "Asia/Tehran";
        var currentStart = BranchClock.FromLocal(date, new TimeOnly(8, 30), zoneId).ToUniversalTime();
        var nineStart = BranchClock.FromLocal(date, new TimeOnly(9, 0), zoneId).ToUniversalTime();
        var appt = CreateAppointment(currentStart, currentStart.AddMinutes(30), zoneId);
        var nineAppt = new MoveCalendarRow(Guid.NewGuid(), nineStart, nineStart.AddMinutes(30), "سسسسس", null, zoneId);

        var component = new AdminCalendar();
        Set(component, "MovingAppointment", appt);
        Set(component, "MoveTargetDate", date);
        Set(component, "MoveDayAppointments", new List<MoveCalendarRow> { nineAppt });

        // Select free slot 08:00 -> no conflicts
        Invoke(component, "SelectMoveSlot", new TimeOnly(8, 0));
        Assert.Empty(GetList<MoveCalendarRow>(component, "MoveConflictingAppointments"));

        // Select occupied slot 09:00 -> conflict detected
        Invoke(component, "SelectMoveSlot", new TimeOnly(9, 0));
        var conflicts = GetList<MoveCalendarRow>(component, "MoveConflictingAppointments");
        Assert.Single(conflicts);
        Assert.Equal(nineAppt.Id, conflicts[0].Id);
    }

    [Fact]
    public void GetMoveAppointmentsForSlot_detects_multi_slot_overlapping_appointments()
    {
        var date = new DateOnly(2026, 12, 12);
        var zoneId = "Asia/Tehran";
        var eightStart = BranchClock.FromLocal(date, new TimeOnly(8, 0), zoneId).ToUniversalTime();
        var tenStart = BranchClock.FromLocal(date, new TimeOnly(10, 0), zoneId).ToUniversalTime();
        var appt = CreateAppointment(tenStart, tenStart.AddMinutes(30), zoneId);
        // 60-minute appointment from 08:00 to 09:00
        var longAppt = new MoveCalendarRow(Guid.NewGuid(), eightStart, eightStart.AddMinutes(60), "مشتری ۶۰ دقیقه‌ای", null, zoneId);

        var component = new AdminCalendar();
        Set(component, "MovingAppointment", appt);
        Set(component, "MoveTargetDate", date);
        Set(component, "MoveDayAppointments", new List<MoveCalendarRow> { longAppt });

        var at0800 = (List<MoveCalendarRow>)Invoke(component, "GetMoveAppointmentsForSlot", new TimeOnly(8, 0))!;
        var at0830 = (List<MoveCalendarRow>)Invoke(component, "GetMoveAppointmentsForSlot", new TimeOnly(8, 30))!;
        var at0900 = (List<MoveCalendarRow>)Invoke(component, "GetMoveAppointmentsForSlot", new TimeOnly(9, 0))!;

        Assert.Single(at0800);
        Assert.Single(at0830);
        Assert.Empty(at0900);
    }

    [Fact]
    public async Task SubmitMoveAsync_rejects_same_time_without_touching_database()
    {
        var date = new DateOnly(2026, 12, 12);
        var zoneId = "Asia/Tehran";
        var startUtc = BranchClock.FromLocal(date, new TimeOnly(8, 30), zoneId).ToUniversalTime();
        var appt = CreateAppointment(startUtc, startUtc.AddMinutes(30), zoneId);

        var component = new AdminCalendar();
        Set(component, "MovingAppointment", appt);
        Set(component, "MoveTargetDate", date);
        Set(component, "MoveTargetTime", new TimeOnly(8, 30));

        await (Task)Invoke(component, "SubmitMoveAsync")!;

        var error = (string?)typeof(AdminCalendar).GetField("MoveError", PrivateInstance)!.GetValue(component);
        Assert.False(string.IsNullOrWhiteSpace(error));
    }

    [Fact]
    public void OnSlotClicked_orders_active_appointments_before_cancelled_ones()
    {
        var start = DateTimeOffset.UtcNow;
        var cancelled = CreateAppointment(start, start.AddMinutes(30), "Asia/Tehran");
        cancelled.Status = AppointmentStatus.Cancelled;
        var confirmed = CreateAppointment(start, start.AddMinutes(30), "Asia/Tehran");
        confirmed.Status = AppointmentStatus.Confirmed;

        var component = new AdminCalendar();
        Invoke(component, "OnSlotClicked", new TimeOnly(8, 30), new List<Appointment> { cancelled, confirmed });

        var details = typeof(AdminCalendar).GetField("SelectedSlotDetails", PrivateInstance)!.GetValue(component)!;
        var ordered = (List<Appointment>)details.GetType().GetProperty("Appointments")!.GetValue(details)!;
        Assert.Equal(2, ordered.Count);
        Assert.Equal(confirmed.Id, ordered[0].Id);
        Assert.Equal(cancelled.Id, ordered[1].Id);
    }

    [Fact]
    public void MoveDaySlots_and_GetMoveAppointmentsForSlot_preserve_20m_and_50m_boundaries()
    {
        var date = new DateOnly(2026, 12, 13);
        var zoneId = "Asia/Tehran";
        var t0830 = BranchClock.FromLocal(date, new TimeOnly(8, 30), zoneId).ToUniversalTime();
        var t0850 = BranchClock.FromLocal(date, new TimeOnly(8, 50), zoneId).ToUniversalTime();
        var appt20 = CreateAppointment(t0830, t0830.AddMinutes(20), zoneId);
        var appt50 = new MoveCalendarRow(Guid.NewGuid(), t0850, t0850.AddMinutes(50), "مشتری متفرقه ۵۰ دقیقه‌ای", null, zoneId);

        var intervals = new[] { new TimeInterval(new TimeOnly(8, 0), new TimeOnly(11, 0)) };
        var activeRanges = new[]
        {
            (new TimeOnly(8, 30), new TimeOnly(8, 50)),
            (new TimeOnly(8, 50), new TimeOnly(9, 40)),
        };
        var slots = AvailabilityResolver.GridSlots(intervals, activeRanges, [new TimeOnly(8, 30), new TimeOnly(8, 50)]);

        var component = new AdminCalendar();
        Set(component, "MovingAppointment", appt20);
        Set(component, "MoveTargetDate", date);
        Set(component, "MoveDayAppointments", new List<MoveCalendarRow> { appt50 });
        Set(component, "MoveDaySlots", slots);

        Assert.Equal(
            [new TimeOnly(8, 0), new TimeOnly(8, 30), new TimeOnly(8, 50), new TimeOnly(9, 40), new TimeOnly(10, 10), new TimeOnly(10, 40)],
            slots.Select(s => s.Time).ToArray());

        Assert.True(InvokeBool(component, "IsMoveSlotCurrent", new TimeOnly(8, 30)));
        Assert.Single((List<MoveCalendarRow>)Invoke(component, "GetMoveAppointmentsForSlot", new TimeOnly(8, 50))!);
        Assert.Empty((List<MoveCalendarRow>)Invoke(component, "GetMoveAppointmentsForSlot", new TimeOnly(9, 40))!);
    }

    [Fact]
    public async Task MoveOrSwapAsync_moves_appointment_and_frees_previous_slot_in_postgres()
    {
        var connection = Environment.GetEnvironmentVariable("BENOBAT_TEST_DB");
        if (string.IsNullOrWhiteSpace(connection)) Assert.Skip("Set BENOBAT_TEST_DB to an initialized disposable PostgreSQL database.");

        await using var db = new AppDbContext(new DbContextOptionsBuilder<AppDbContext>().UseNpgsql(connection).Options);
        var business = new Business { Name = "Move test biz", Slug = "move-test-" + Guid.NewGuid().ToString("N") };
        var branch = new Branch { Name = "Main", BusinessId = business.Id, TimeZoneId = "Asia/Tehran" };
        var service = new Service { Name = "Service", BusinessId = business.Id, DurationMinutes = 30, Price = 1000 };
        var resource = new Resource { Name = "Ali", BranchId = branch.Id };
        var otherResource = new Resource { Name = "Reza", BranchId = branch.Id };
        var customer = new AppUser { Id = Guid.NewGuid(), UserName = "move-cust-" + Guid.NewGuid().ToString("N"), DisplayName = "تست علی" };
        db.AddRange(business, branch, service, resource, otherResource, customer);

        var date = BranchClock.Today("Asia/Tehran").AddDays(5);
        var t0800 = BranchClock.FromLocal(date, new TimeOnly(8, 0), "Asia/Tehran").ToUniversalTime();
        var t0830 = BranchClock.FromLocal(date, new TimeOnly(8, 30), "Asia/Tehran").ToUniversalTime();

        var appt = new Appointment
        {
            BranchId = branch.Id, ServiceId = service.Id, ResourceId = resource.Id, CustomerId = customer.Id,
            StartsAt = t0800, EndsAt = t0800.AddMinutes(30), Status = AppointmentStatus.Confirmed
        };
        var otherProviderAppt = new Appointment
        {
            BranchId = branch.Id, ServiceId = service.Id, ResourceId = otherResource.Id, CustomerId = customer.Id,
            StartsAt = t0800, EndsAt = t0800.AddMinutes(30), Status = AppointmentStatus.Confirmed
        };
        db.Appointments.AddRange(appt, otherProviderAppt);
        await db.SaveChangesAsync(TestContext.Current.CancellationToken);

        try
        {
            // Moving to same time is rejected
            var sameTime = await AppointmentMoveService.MoveOrSwapAsync(db, appt.Id, t0800, null, false, TestContext.Current.CancellationToken);
            Assert.False(sameTime.Success);
            Assert.Equal(400, sameTime.StatusCode);

            // Move 08:00 -> 08:30
            var moved = await AppointmentMoveService.MoveOrSwapAsync(db, appt.Id, t0830, null, false, TestContext.Current.CancellationToken);
            Assert.True(moved.Success);

            var activeForAli = await db.Appointments.AsNoTracking()
                .Where(a => a.BranchId == branch.Id && a.ResourceId == resource.Id && a.DeletedAt == null)
                .ToListAsync(TestContext.Current.CancellationToken);
            var single = Assert.Single(activeForAli);
            Assert.Equal(t0830, single.StartsAt);
            Assert.Equal(t0830.AddMinutes(30), single.EndsAt);
        }
        finally
        {
            await db.Appointments.IgnoreQueryFilters().Where(x => x.BranchId == branch.Id).ExecuteDeleteAsync(TestContext.Current.CancellationToken);
            await db.Resources.IgnoreQueryFilters().Where(x => x.BranchId == branch.Id).ExecuteDeleteAsync(TestContext.Current.CancellationToken);
            await db.Services.IgnoreQueryFilters().Where(x => x.Id == service.Id).ExecuteDeleteAsync(TestContext.Current.CancellationToken);
            await db.Branches.IgnoreQueryFilters().Where(x => x.Id == branch.Id).ExecuteDeleteAsync(TestContext.Current.CancellationToken);
            await db.Businesses.IgnoreQueryFilters().Where(x => x.Id == business.Id).ExecuteDeleteAsync(TestContext.Current.CancellationToken);
            await db.Users.IgnoreQueryFilters().Where(x => x.Id == customer.Id).ExecuteDeleteAsync(TestContext.Current.CancellationToken);
        }
    }

    private static Appointment CreateAppointment(DateTimeOffset startUtc, DateTimeOffset endUtc, string timeZoneId)
    {
        var business = new Business { Name = "تست" };
        var branch = new Branch { Name = "مرکزی", BusinessId = business.Id, Business = business, TimeZoneId = timeZoneId };
        var service = new Service { Name = "خدمت", BusinessId = business.Id, Business = business };
        var customer = new AppUser { Id = Guid.NewGuid(), DisplayName = "تست علی" };
        return new Appointment
        {
            BranchId = branch.Id, Branch = branch, ServiceId = service.Id, Service = service,
            CustomerId = customer.Id, Customer = customer, ResourceId = Guid.NewGuid(),
            StartsAt = startUtc, EndsAt = endUtc, Status = AppointmentStatus.Confirmed
        };
    }

    private static void Set(object target, string field, object? value) =>
        target.GetType().GetField(field, PrivateInstance)!.SetValue(target, value);

    private static bool GetBool(object target, string property) =>
        (bool)target.GetType().GetProperty(property, PrivateInstance)!.GetValue(target)!;

    private static bool InvokeBool(object target, string method, params object[] args) =>
        (bool)Invoke(target, method, args)!;

    private static object? Invoke(object target, string method, params object[] args) =>
        target.GetType().GetMethod(method, PrivateInstance)!.Invoke(target, args);

    private static List<T> GetList<T>(object target, string field) =>
        (List<T>)target.GetType().GetField(field, PrivateInstance)!.GetValue(target)!;
}
