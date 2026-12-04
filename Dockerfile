FROM mcr.microsoft.com/dotnet/sdk:10.0 AS build
WORKDIR /src

COPY Directory.Build.props NuGet.Config ./
COPY src/BeNobat.Web/BeNobat.Web.csproj src/BeNobat.Web/
RUN dotnet restore src/BeNobat.Web/BeNobat.Web.csproj

COPY src/BeNobat.Web/ src/BeNobat.Web/
RUN dotnet publish src/BeNobat.Web/BeNobat.Web.csproj -c Release -o /app/publish --no-restore

FROM mcr.microsoft.com/dotnet/aspnet:10.0 AS final
WORKDIR /app
COPY --from=build /app/publish .
COPY publish/wwwroot/_framework ./wwwroot/_framework
RUN mkdir -p /tmp/keys && chown -R $APP_UID:0 /tmp/keys
USER $APP_UID
EXPOSE 8080
EXPOSE 7860
ENV ASPNETCORE_HTTP_PORTS=8080;7860
ENV ASPNETCORE_URLS=http://+:8080;http://+:7860
ENV DataProtection__KeysPath=/tmp/keys
ENTRYPOINT ["dotnet", "BeNobat.Web.dll"]
