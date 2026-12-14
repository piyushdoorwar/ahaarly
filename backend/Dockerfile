FROM mcr.microsoft.com/dotnet/sdk:10.0 AS build
WORKDIR /src
COPY backend/global.json backend/dotnet-tools.json ./backend/
COPY backend/Ahaarly.Api/Ahaarly.Api.csproj ./backend/Ahaarly.Api/
WORKDIR /src/backend
RUN dotnet restore Ahaarly.Api && dotnet tool restore
COPY backend/Ahaarly.Api/ ./Ahaarly.Api/
COPY app/src/main/resources/ahaarly-nutrients.json /src/app/src/main/resources/
COPY shared/label-insights/LI-2026-1.json shared/label-insights/LI-2026-2.json /src/shared/label-insights/
COPY site/ /src/site/
RUN dotnet publish Ahaarly.Api --configuration Release --no-restore --output /out
RUN ConnectionStrings__Catalog='Host=localhost;Database=ahaarly;Username=postgres' \
    dotnet ef migrations bundle --project Ahaarly.Api --context CatalogDb --configuration Release --output /out/efbundle

FROM mcr.microsoft.com/dotnet/aspnet:10.0
WORKDIR /app
COPY --chown=app:app --from=build /out/ ./
USER app
EXPOSE 8080
ENTRYPOINT ["dotnet", "Ahaarly.Api.dll"]
