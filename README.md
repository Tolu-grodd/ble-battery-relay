# BLE Battery Relay

Read an inverter's battery percentage over Bluetooth at home, and see it from anywhere.

```
Inverter --Bluetooth--> Hub phone (Android) --HTTPS--> Cloud API + database --HTTPS--> Viewer (web page)
```

Bluetooth only reaches about 10 metres, and most inverters accept a single connection. So a spare
Android phone stays next to the inverter, holds that connection, and forwards each reading to a small
cloud API. Everything else reads from the API.

| Folder | What it is |
|---|---|
| `hub-app/` | Android app (Kotlin). Foreground service: BLE link, frame decoder, uploader, auto-start on boot. |
| `worker/` | Cloudflare Worker + D1 database. `POST /api/reading`, `GET /api/latest`, `GET /api/history`, plus optional Tuya plug switching. |
| `viewer/` | Single static web page. Shows the live percentage, a 24 h chart, and a "hub offline" warning. |
| `viewer-app/` | Native Android viewer (Kotlin): same screen as the web page, plus background low-battery and hub-offline notifications. |
| `docs/` | Illustrated guides (PDF): the whole system, and a step-by-step hub phone setup. |

## 1. Deploy the cloud API

```bash
cd worker
npm install
npx wrangler d1 create battery          # copy the database_id into wrangler.toml
npm run db:init
npx wrangler secret put HUB_KEY         # long random string, used by the hub phone
npx wrangler secret put VIEW_KEY        # different long random string, used by the viewer
npm run deploy
```

Test it:

```bash
curl -X POST https://<your-worker>.workers.dev/api/reading \
  -H "x-hub-key: <HUB_KEY>" -H "content-type: application/json" -d '{"soc": 78}'
curl https://<your-worker>.workers.dev/api/latest -H "x-view-key: <VIEW_KEY>"
```

## 2. Teach the hub your inverter's frame format

Open `hub-app/app/src/main/java/dev/batteryrelay/hub/Settings.kt` and edit the `Protocol` object:
service and characteristic UUIDs, frame header, the frame type that carries the battery, and the byte
offset of the percentage. The bundled `FrameDecoder` handles frames shaped
`header | type | length(2) | payload | CRC16-Modbus`, including frames split over several notifications.
If your device uses another layout, replace `FrameDecoder` (its unit tests show the expected behaviour).

How to find the right byte: log packets while watching the manufacturer's app, note the percentage next
to each packet, and look for the byte that equals the percentage and moves slowly. Details are in the PDF.

```bash
cd hub-app   # needs Gradle 8.x + Android SDK; or just open the folder in Android Studio
gradle :app:testDebugUnitTest
```

Install on the spare phone, enter the server address, hub key and the inverter's Bluetooth address, and
press **Save and start**. Then turn off battery optimisation for the app, keep the phone charging, and
keep the manufacturer's app closed (only one Bluetooth connection is allowed).

## 3. Open the viewer

Host `viewer/index.html` anywhere static (Cloudflare Pages, GitHub Pages) or open it from your phone,
enter the server address and view key once, and add it to the home screen.

## Optional: switch smart plugs (Tuya)

The Worker can also switch Tuya smart plugs. The Tuya keys stay in the Worker; viewers never call Tuya.

1. Pair the plugs in the Smart Life / Tuya Smart app, then create a project at <https://iot.tuya.com>
   (the data center must match your app account's region), authorise *IoT Core* and *Authorization
   Token Management*, and link your app account by scanning the QR code. The PDF in `docs/` has the
   full step-by-step instructions.
2. Set `TUYA_BASE_URL` and `TUYA_DEVICE_IDS` in `worker/wrangler.toml`, then:

```bash
npx wrangler secret put TUYA_ACCESS_ID
npx wrangler secret put TUYA_ACCESS_SECRET
npm run db:init && npm run deploy
curl https://<your-worker>.workers.dev/api/switches -H "x-view-key: <VIEW_KEY>"
curl -X POST https://<your-worker>.workers.dev/api/switch -H "x-view-key: <VIEW_KEY>" \
  -H "content-type: application/json" -d '{"device":"<device id>","on":false}'
```

Tuya's free trial has a small monthly call quota, so `worker/src/tuya.js` caches the access token,
fetches all plugs in one call cached for a minute, enforces a daily call budget (reads stop at
`TUYA_DAILY_SOFT_LIMIT`, commands at `TUYA_DAILY_HARD_LIMIT`), and pauses for 45 minutes if Tuya
reports the quota is used up. Check the current quota in your Tuya console and adjust the limits.

## Safety notes

- The hub only reads. It never writes commands to the inverter.
- Keys are typed into the app and stored on the phone; nothing secret lives in the repository.
- The hub makes outgoing connections only: no port forwarding or static IP is needed.

## License

MIT
