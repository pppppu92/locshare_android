# Google Sheets location sharing setup

Every member's app overwrites its own row in one shared spreadsheet with its latest location, through a Google Apps Script (GAS) web app. The app's Map tab reads all rows from the same web app and shows them as markers.

## 1. Create the spreadsheet and script (one person, once)

1. Create a Google Spreadsheet. The header row (`id | name | timestamp | latitude | longitude | accuracy_m | map | tier | speed_mps`) is written automatically on the first upload.
2. Extensions → Apps Script, replace the code with:

```javascript
const HEADER = ['id', 'name', 'timestamp', 'latitude', 'longitude', 'accuracy_m', 'map', 'tier', 'speed_mps'];

const PLACES = '場所';

function getSheet_() {
  // Skip the places tab, so that locations are never written to it even if it is moved to the front
  const sheet = SpreadsheetApp.getActiveSpreadsheet().getSheets().find(s => s.getName() !== PLACES);
  if (sheet.getLastRow() === 0) sheet.appendRow(HEADER);
  return sheet;
}

function json_(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

// Overwrite the sender's row (matched by device id) with its latest location; append if new.
function doPost(e) {
  const r = JSON.parse(e.postData.contents);
  if (!r.id || ![r.timestamp, r.latitude, r.longitude].every(Number.isFinite)) {
    return json_({ ok: false });
  }
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    const sheet = getSheet_();
    const row = [
      // The leading ' stores the value as text, so that it is never evaluated as a formula
      "'" + r.id, "'" + r.name, new Date(r.timestamp), r.latitude, r.longitude, r.accuracy,
      'https://www.google.com/maps/search/?api=1&query=' + r.latitude + ',' + r.longitude,
      r.tier || '',
      r.speed == null ? '' : r.speed,
    ];
    const ids = sheet.getRange(1, 1, sheet.getLastRow(), 1).getValues().map(v => String(v[0]));
    const idx = ids.indexOf(String(r.id));
    const rowNum = idx >= 1 ? idx + 1 : sheet.getLastRow() + 1;
    sheet.getRange(rowNum, 1, 1, row.length).setValues([row]);
    // Write before releasing the lock, or the next request may pick the same new row
    SpreadsheetApp.flush();
  } finally {
    lock.releaseLock();
  }
  return json_({ ok: true });
}

// Registered places, written by hand. The header row and rows without a name or coordinates are skipped.
function getPlaces_() {
  const sheet = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(PLACES);
  if (!sheet) return [];
  return sheet.getDataRange().getValues().slice(1)
    .filter(v => v[0] !== '' && v[1] !== '' && v[2] !== '')
    .map(v => ({
      name: String(v[0]),
      latitude: Number(v[1]),
      longitude: Number(v[2]),
      radius: Number(v[3]) || 200,
    }));
}

// Return every member's latest location and the registered places.
function doGet() {
  const locations = getSheet_().getDataRange().getValues().slice(1)
    .filter(v => v[0] !== '')
    .map(v => ({
      id: String(v[0]),
      name: String(v[1]),
      timestamp: new Date(v[2]).getTime(),
      latitude: Number(v[3]),
      longitude: Number(v[4]),
      accuracy: Number(v[5]),
      tier: String(v[7] || ''),
      speed: v[8] === '' || v[8] == null ? null : Number(v[8]),
    }));
  return json_({ locations, places: getPlaces_() });
}
```

3. Upgrading an existing sheet: type `tier` into cell H1 and `speed_mps` into cell I1 by hand (the header is only written to an empty sheet), then redeploy as below.
4. Deploy → New deployment → type "Web app", Execute as: Me, Who has access: Anyone. Copy the `/exec` URL. After editing the script, use Deploy → Manage deployments → Edit → New version so the same URL serves the new code.
5. Optional: to show and notify by place name, add a tab named `場所` with the header row `名前 | 緯度 | 経度 | 半径(m)` and one place per row. Put latitude and longitude in separate cells. An empty radius means 200 m. Fixes are only accurate to about 100 m, so with a smaller radius an arrival can be missed. Changes reach every device at its next fetch, without redeploying.
6. Share the `/exec` URL only with the members who should see each other.

Anyone with the URL can read every member's location and overwrite rows. Do not post it publicly or put it in the repository.

## 2. Configure each member's app

Open the app → Settings tab. A new display name or GAS URL saved while recording is used right away, without waiting for the usual interval.

- Display name: the label shown on the map. Required; nothing is uploaded until it is set.
- Notify when another member starts moving or arrives at a registered place (off by default): while this device is recording, at each upload timing (at least about every 10 min while stationary) it reads all rows and notifies when another member's tier changes from STATIONARY to a moving tier, or when a member who is STATIONARY again is over 150 m away from the previous place. If the member was staying in a registered place, its name is included (自宅から移動を始めました). Becoming STATIONARY inside a registered place is notified as an arrival (自宅に到着しました), so passing by is not reported, and it arrives at least 5 min late. Restarting recording inside a place can report a departure and an arrival. A member who went out and came back to the same place between two checks is not reported. The first check after turning it on only records the current state. Rows written by the old script (no `tier`) never trigger it.
- GAS URL: paste the shared `/exec` URL → Save. It must start with `https://script.google.com/` and end with `/exec`. Saving an empty value clears it.
- Map center (optional): `latitude,longitude` (e.g. copied from Google Maps; full-width characters are normalized). The Map tab centers on this point and zooms so every member fits. Saving an empty value clears it.

Each install gets a random device id (stored in SharedPreferences) that identifies its row, so renaming keeps the same row. The settings are not backed up or transferred to a new device, so enter them again there. Reinstalling the app creates a new id and a new row; delete the old row by hand.

## 3. Add a Google TV Streamer (4K) as a viewer

The TV is view-only: it has no monitoring tab, never uploads its own location, and opens on the Map tab, which always auto-refreshes. It adds no row to the spreadsheet. You need a computer with `adb` and this repository on the same network as the Streamer.

1. On the Streamer, open Settings → System → About and select "Android TV OS build" 7 times to unlock developer options.
2. Settings → System → Developer options → turn on Wireless debugging → "Pair device with pairing code". An IP address with a port and a 6-digit code appear. Menu names may differ between OS versions.
3. On the computer, pair with that address (first time only), then connect with the IP address and port shown on the Wireless debugging screen itself (a different port from the pairing one):

   ```bash
   adb pair <ip>:<pairing-port>
   ```

   ```bash
   adb connect <ip>:<port>
   ```

4. Install the app. If other devices are also connected to `adb`, set `ANDROID_SERIAL=<serial>` so that only the TV is targeted. Use the name in the first column of `adb devices -l` on the line with `model:Google_TV_Streamer`. It is either `<ip>:<port>` or, when `adb` found the TV automatically, a name like `adb-XXXX._adb-tls-connect._tcp`; in that case `<ip>:<port>` fails with "Connected device with serial ... not found".

   ```bash
   ./gradlew installDebug
   ```

5. Open LocShare from the TV's app list and select the Settings tab. Enter the GAS URL → Save; optionally set the map center. No display name is needed. To avoid typing the long URL with the remote, use the keyboard in the Google TV app on a phone and paste it.
6. Turn Wireless debugging off again when you are done.

To move the map, select 地図を操作 on the Map tab (focused when the tab opens). The arrow keys then scroll, OK zooms in, holding OK keeps zooming out, and Back returns to the view that fits every member. While this is active, refreshes update the markers but do not move the map.

After 10 min without remote input the auto-refresh pauses; press any button on the remote to resume it. To update the app later, turn Wireless debugging on, `adb connect` and run `./gradlew installDebug` again (the settings are kept).

## Behavior

- Recording runs only while monitoring (the foreground service) is on.
- Fused Location with balanced power accuracy (~100 m). The interval follows the movement speed (`service/SpeedTier.kt`), estimated from the device's speed when reliable, otherwise from the distance between fixes minus their accuracy:

  | Tier (`tier` column) | Speed | Fix interval | OS batching / upload interval |
  |---|---|---|---|
  | STATIONARY | < 0.5 m/s | 10 min (no batching) | 20 min |
  | WALKING (initial) | < 2.2 m/s | 1 min | 2 min |
  | CYCLING | < 7 m/s | 30 s | 1 min |
  | VEHICLE | ≥ 7 m/s | 15 s | 15 s |

  Faster tiers apply immediately; slower tiers after 3 consecutive slower estimates, or STATIONARY after 5 min within 100 m. While stationary, the location is checked every 10 min; when the device's motion sensor fires, it is checked every 60 s for up to 5 min, so leaving usually shows up within a few minutes (up to about 10 min without the sensor, or right after a false alarm).
- Fixes with unknown accuracy or worse than 100 m are ignored while a better one arrived within the tier's upload interval, so the marker does not jump. While the 60 s checks after a motion sensor event run, they are used after 2 min without a better one, but only to detect leaving: until the usual 20 min have passed without a better one, they are not sent unless the device has left.
- Only the newest pending fix is sent (overwriting the member's row) at the tier's upload interval and right after a tier change; older pending fixes are discarded after a successful upload. Failed uploads are retried with exponential backoff (30 s up to 10 min).
- Each upload also sends the smoothed speed estimate (`speed_mps`, m/s; empty until the first estimate). The Map tab shows it as km/h (時速○km) next to each member.
- A STATIONARY member inside a registered place is listed with the place name (the nearest one if several match).
- A member whose row is older than 30 min is shown as 更新停止中 (dimmed, warning color), or as 静止中 if its tier is STATIONARY; no speed is shown then.
- The Map tab loads all rows when opened, every 60 s while it stays open (30 s while another member is in a vehicle; paused after 10 min without interaction; can be turned off with the 地図の自動更新 toggle), and when the refresh button is tapped (OpenStreetMap tiles via osmdroid, no API key).
