# Privacy Policy for MotoLog

**Effective Date:** December 7, 2026  
**Last Updated:** December 26, 2026  
**Contact Email:** [zuwiabrar@gmail.com](mailto:zuwiabrar@gmail.com)

---

### 1. Introduction

MotoLog ("the App", "we", "us", or "our") is an Android application designed for motorcycle riders to track ride distance, live speed, moving time, and motorcycle maintenance.

We strongly believe that your motorcycle ride history and locations belong exclusively to you. MotoLog is built with an **on-device-only architecture**: your rides, routes, GPS coordinates, garage information, and fuel logs remain on your physical device. We do not operate user accounts, do not maintain remote cloud servers for ride storage, and do not track or profile you.

---

### 2. Information Handled by MotoLog and Where It Is Stored

All personal and ride data recorded by MotoLog is stored locally in the app's private SQLite/Room database on your device:

1. **Precise GPS Location Data**:
   - **What is recorded**: While an active ride is recording (between pressing Start and Stop), MotoLog records latitude, longitude, timestamp, GPS speed, accuracy radius, and elevation.
   - **Storage**: Stored locally on your device in the app's internal database (`rides` and `ride_points` tables).
   - **When location is accessed**: Location updates run **only** while a ride is active. When you stop a ride, location updates cease immediately, the foreground service terminates, and the location indicator is released. MotoLog never requests or uses background location when no ride is active.
2. **Motorcycle & Garage Data**:
   - Make, model, custom nickname, registration number, and odometer readings.
   - Maintenance tasks (intervals, last completed dates, and odometers).
   - Fuel logs (date, odometer reading, liters filled, fuel cost, and notes).
   - **Storage**: Stored locally on your device in the app's internal database.
3. **App Preferences & Settings**:
   - Display units (Metric vs Imperial), theme preference, auto-pause toggle, tracking mode, and speed alert threshold.
   - **Storage**: Stored locally on your device via Android Jetpack DataStore Preferences.

---

### 3. Network Connections & Third-Party Services

MotoLog does not send your ride coordinates, statistics, or personal data to any developer servers (there are none). The **only** network activity is for public map display tiles, destination/route lookups you start, and a one-time place-name lookup for each finished ride, all described below:

1. **Vector Map Tiles (OpenFreeMap / OpenMapTiles)**:
   - When you view a map on the Live Map, Destination, Ride Summary, or Ride Detail screen, MotoLog connects over HTTPS to OpenFreeMap CDN servers to fetch static vector map tiles, fonts, and icons.
   - **What the map provider can see**: Like standard web requests, OpenFreeMap sees your public IP address and the tile coordinates requested for display.
   - **Attribution**: Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, styles and tiles by [OpenFreeMap](https://openfreemap.org) and OpenMapTiles.
2. **Routing, Destination Search & Ride Place Names (GraphHopper / OSRM / Photon)**:
   - **Route calculation**: When you plan a route (and when MotoLog reroutes you during that navigation), the app sends your **precise current position and the destination coordinates** over HTTPS to the routing provider: GraphHopper Cloud if configured, otherwise your self-hosted endpoint, falling back to the public OSRM demo server (`router.project-osrm.org`).
   - **Destination search**: When you search for a place, the app sends the search text (and, if nearby results are enabled, your current position to rank nearby results) to GraphHopper, your self-hosted endpoint, or the Photon geocoder (`photon.komoot.io`).
   - **Ride place names**: When you stop (or recover) a ride, MotoLog looks up the place names of the ride's **first and last point** once (reverse geocoding with the same providers) to name the ride, e.g. "Pune → Lonavala". Only those two coordinates are sent, never the rest of the track.
   - **What the providers receive**: Only the coordinates or text needed for that request, plus your IP address as part of any internet request. MotoLog **never** transmits user accounts, hardware identifiers, or ride histories to these services, and keeps no copy of these requests anywhere off your device. The providers process the request to return a result; their own logging is governed by their privacy policies ([GraphHopper](https://www.graphhopper.com/privacy/), [Photon / komoot](https://www.komoot.com/privacy), [OSRM project](https://project-osrm.org/)).
   - **Local Storage & Offline Autonomy**: Once calculated, the route snapshot is retained strictly on your device. Live route tracking, off-route detection, and progress matching operate offline using on-device GPS matching.
   - **Optional**: Rides record without any of these requests. Navigation can be switched off in Settings.
   - **Attribution**: Routing data powered by GraphHopper and OSRM; geocoding by Photon; map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors.
3. **Crash Reporting & Diagnostics**:
   - MotoLog **does not include third-party analytics or crash-tracking SDKs**.
4. **Rider Responsibility & Safety Disclaimer**:
   - Speed data and route progress are GPS-derived and are not a legal speedometer. Always obey traffic laws and do not interact with the device while riding.

---

### 4. User-Controlled Exports & Backups

- **GPX and CSV Exports**: Triggered only by you via Android's Storage Access Framework (`OpenDocument` / `CreateDocument`).
- **Full ZIP Backup & Restore**: Stored wherever you choose via Android's Storage Access Framework. Because raw ZIP backups contain GPS coordinates, keep backup archives only in trusted locations.
- **Android Cloud Auto-Backup Exclusion**: MotoLog excludes the Room location database from automated Google Drive backups (`data_extraction_rules.xml` and `backup_rules.xml`).

---

### 5. Advertisements & Data Selling

- **Zero Ads**: MotoLog contains no advertisements.
- **No Data Selling**: We do not sell, rent, or trade your data under any circumstances.

---

### 6. Data Retention and Deletion

- **In-App Deletion**: Delete individual rides at any time from History (with confirmation and Undo).
- **Complete Deletion**: Clear MotoLog's storage in Android App Settings or uninstall MotoLog to erase all stored rides, motorcycles, settings, and cached tiles immediately.

---

### 7. Children's Privacy

MotoLog is designed for licensed motorcycle riders and does not knowingly collect data from children under 13 (or under 16 in the EU).

---

### 8. Contact Us

If you have questions or concerns regarding this Privacy Policy:
- **Maintainer**: [@Imagiyy](https://github.com/Imagiyy)
- **Email**: [zuwiabrar@gmail.com](mailto:zuwiabrar@gmail.com)
