# Data Sources and Licences

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

| Source | Used for | Licence / terms | Status |
| --- | --- | --- | --- |
| **Synthetic simulator** (this repo) | All traffic data | Project's own | In use |
| **OpenStreetMap tiles** via the ArcGIS Maps SDK `OpenStreetMapLayer` | Basemap when no ArcGIS key is configured | ODbL; attribution shown on the map; light demo use within the OSM tile usage policy | In use |
| **OpenStreetMap data** (Overpass API extract, 2026-12-11) | Locations and names of the 120 seeded sites: real signalised intersections in the Parramatta, Sydney and Liverpool CBDs (`V3__real_intersections.sql`) | **ODbL 1.0**, © OpenStreetMap contributors. The 120-row extract is a derivative database and is offered under the ODbL; attribution is in the migration header, here, and on the map. Only positions and street names are used; all traffic, modes and alerts stay synthetic | In use |
| **ArcGIS Maps SDK for JavaScript** (`@arcgis/core`) | Map rendering | Esri master licence terms; ArcGIS Location Platform free tier when a key is used | In use (no key by default) |
| **ArcGIS feature service stub** (`e2e/stubs`) | Local LGA lookups (synthetic boxes) | Project's own | In use locally |
| NSW Spatial Services administrative boundaries (ArcGIS REST) | Optional real LGA lookups and the boundary layer | To be checked before use (expected CC BY 4.0) | **Not used**: licence not yet verified |
| TfNSW Open Data traffic volumes | Optional realistic daily profiles | To be checked before use | **Not used** |

Rule (CLAUDE.md): a public source is used only after its licence has been checked and recorded here.
