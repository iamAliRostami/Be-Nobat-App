using System.Linq.Expressions;
using BeNobat.Web.Domain;

namespace BeNobat.Web.Application;

public sealed record MoveCalendarRow(Guid Id, DateTimeOffset StartsAt, DateTimeOffset EndsAt,
    string DisplayName, string? Email, string TimeZoneId)
{
    public static readonly Expression<Func<Appointment, MoveCalendarRow>> Projection = a => new(
        a.Id, a.StartsAt, a.EndsAt, a.Customer.DisplayName, a.Customer.Email, a.Branch.TimeZoneId);
}
