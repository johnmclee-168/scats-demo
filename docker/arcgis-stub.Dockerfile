# ArcGIS feature-service stub image (synthetic LGA boxes) used as a sidecar of site-api in the AWS demo,
# where no licensed public boundary service is configured (docs/data-sources.md).
FROM node:22-alpine
WORKDIR /stub
COPY e2e/stubs/arcgis-stub.mjs .
USER node
EXPOSE 8090
CMD ["node", "arcgis-stub.mjs"]
