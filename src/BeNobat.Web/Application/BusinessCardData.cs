using System.Linq.Expressions;
using BeNobat.Web.Domain;

namespace BeNobat.Web.Application;

/// <summary>Card-sized database projection; media bytes and review bodies stay in the database.</summary>
public sealed record BusinessCardData(Guid Id, string Name, string Category, string City,
    string Address, bool HasHeader, int ReviewCount, double? AverageRating, DateTimeOffset CreatedAt)
{
    public static readonly Expression<Func<Business, BusinessCardData>> Projection = b => new(
        b.Id, b.Name, b.Category, b.City,
        b.Branches.OrderBy(branch => branch.Id).Select(branch => branch.Address).FirstOrDefault() ?? b.City,
        b.HeaderContentType != null || b.HeaderData != null,
        b.Reviews.Count(r => r.Status == ReviewStatus.Published),
        b.Reviews.Where(r => r.Status == ReviewStatus.Published).Average(r => (double?)r.Rating),
        b.CreatedAt);
}
