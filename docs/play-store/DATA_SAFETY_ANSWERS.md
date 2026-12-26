# Google Play Data Safety Form: Answers and Reasoning

> **DRAFT, needs my review**  
> *Notice: This document provides suggested answers and the reasoning behind them, based on Google Play's Data Safety definitions and MotoLog's code. Review each answer in Google Play Console under Policy > App content > Data safety. Keep it consistent with `PRIVACY_POLICY.md`.*

---

## What leaves the device, and why it matters for this form

Ride history, GPS track points, garage, maintenance and fuel data stay in the app's private database on the device. No developer server exists, and there are no accounts, ads, analytics or crash SDKs.

Some features do send location off the device to third-party services. Under Google's definitions this is **collection** (data transmitted off the device) and **sharing** (transferred to a third party that is not a service provider acting on the developer's behalf), even though it is processed ephemerally:

| Feature | What is sent | Sent to | When |
| :--- | :--- | :--- | :--- |
| Route calculation (navigation) | Precise origin (current GPS position) and destination coordinates | GraphHopper Cloud (`graphhopper.com`) when a key is configured; otherwise the rider's self-hosted endpoint, falling back to the public OSRM demo server (`router.project-osrm.org`) | Only when the rider plans a route, or an off-route reroute runs during that navigation |
| Destination search | The typed search text, plus the current position as a location bias when nearby results are enabled | GraphHopper geocoding, or the self-hosted endpoint, falling back to Photon (`photon.komoot.io`) | Only when the rider searches |
| Place names for a finished ride | Precise coordinates of the ride's first and last point (reverse geocoding) | GraphHopper geocoding, or the self-hosted endpoint, falling back to Photon | Automatically once, when a ride is stopped or recovered, to name it "Start → End" |
| Map display | Requested tile coordinates (zoom/x/y, which reveal the area being viewed) and the device IP address | OpenFreeMap CDN | Whenever a map is on screen |

None of these requests carry an account, device identifier, or ride history. Results are kept only on the device.

---

## Section 1: Data Collection and Security

### Question 1: Does your app collect or share any of the required user data types?
- **Answer**: **Yes**
- **Reasoning**: Routing, destination search and ride naming transmit precise coordinates to third-party providers (table above). Because they are transmitted off the device, Google counts them as collected, and because the providers are independent third parties, as shared. Answering "No" would contradict the Privacy Policy, which describes these requests.

### Question 2: Is all of the user data collected by your app encrypted in transit?
- **Answer**: **Yes**
- **Reasoning**: All routing, geocoding and tile requests use HTTPS. Cleartext traffic is disabled (`android:usesCleartextTraffic="false"`), and non-localhost routing URLs must be `https://`. Plain HTTP is only allowed for a localhost self-hosted endpoint that the rider configures for testing, which never leaves the device.

### Question 3: Do you provide a way for users to request that their data be deleted?
- **Answer**: **Yes**
- **Reasoning**:
  - Everything MotoLog stores is on the device: rides can be deleted individually from History (with undo), and all data is removed with Android "Clear storage" or by uninstalling.
  - MotoLog keeps no copy of the coordinates sent to routing/geocoding providers, so there is nothing held by the developer to delete. The providers' own retention is covered by their privacy policies (linked from the Privacy Policy).

---

## Section 2: Data Types

### Location → Precise location
- **Collected**: Yes
- **Shared**: Yes (GraphHopper, OSRM public demo server, or Photon, depending on configuration)
- **Processed ephemerally?**: **Yes**. Coordinates are sent only to compute the route, search result or place name, and MotoLog does not store them anywhere off the device.
- **Is collection required or optional?**: **Optional**. Rides record and display without it; it is needed only for navigation, destination search and place-based ride names. Navigation can be switched off in Settings.
- **Is this collection user-initiated?** Routing and search: yes, each request follows a rider action. Ride naming: it runs automatically when the rider stops a ride (the rider chose to record that ride), sending only its first and last point.
- **Purposes**: **App functionality** (route calculation, turn-by-turn guidance, destination search, naming rides by place).
- **Not used for**: analytics, advertising or marketing, personalization, fraud prevention, account management.

### Location → Approximate location
- **Collected / Shared**: Yes, ephemerally, as a consequence of map tile requests (tile coordinates show the area on screen) sent to OpenFreeMap.
- **Optional**, **App functionality** (map display). Rides record without a map on screen.
- *Note*: some reviewers treat tile requests as standard asset loading and not location collection. Because precise location is already declared above for the same purpose, declaring this as well costs nothing and avoids an inconsistency.

### Device or other identifiers
- **Not declared.** The IP address seen by the providers is inherent to any HTTPS request and is not collected or linked by MotoLog. Declare it only if a Play reviewer explicitly asks.

### Everything else (personal info, financial info, health, messages, photos, audio, files, calendar, contacts, app activity, web browsing, app info and performance, device IDs)
- **Not collected.** Garage, fuel and maintenance data, ride history, exports and backups never leave the device unless the rider exports them to a destination they pick (Storage Access Framework / share sheet), which is user-directed file transfer and not collection.

---

## Section 3: Security practices summary (shown on the listing)

- Data is encrypted in transit: **Yes**
- You can request that data be deleted: **Yes** (on-device deletion; nothing is retained by the developer)
- Committed to Play Families Policy: **No** (not designed for children)
- Independent security review: **No**

Expected public label: *"This app may share these data types with third parties: Location"* and *"This app may collect these data types: Location"*, with *"Data is encrypted in transit"* and *"You can request that data be deleted"*.

---

## Consistency checklist

- `docs/play-store/PRIVACY_POLICY.md` section 3 describes the same providers, the automatic ride-naming lookup, and that coordinates are not stored by MotoLog off the device.
- If ride naming is ever made opt-in or switched off by default, update the "user-initiated" answer above.
- If a different routing or geocoding provider is added, add it to the table and to the Privacy Policy before release.
