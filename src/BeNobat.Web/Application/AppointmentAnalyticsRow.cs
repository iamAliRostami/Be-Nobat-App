using System.Linq.Expressions;
using BeNobat.Web.Domain;

namespace BeNobat.Web.Application;

public sealed record AppointmentAnalyticsRow(Guid BranchId, Guid BusinessId, Guid? ResourceId,
    string BranchName, string BusinessName, string? ResourceName, AppointmentStatus Status,
    decimal FinalPrice, DateTimeOffset StartsAt, DateTimeOffset EndsAt)
{
    public static readonly Expression<Func<Appointment, AppointmentAnalyticsRow>> Projection = a => new(
        a.BranchId, a.Branch.BusinessId, a.ResourceId, a.Branch.Name, a.Branch.Business.Name,
        a.Resource == null ? null : a.Resource.Name, a.Status, a.FinalPrice, a.StartsAt, a.EndsAt);
}
