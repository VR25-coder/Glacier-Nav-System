# GLACIER NAV 0.7.0 experimental priority BLE

Install the same APK on both phones. Leave the helmet intercom paired with Admin. Pair Admin and NAV through Android Bluetooth settings and select the other phone in each app. Select **Priority BLE** on both. Grant Bluetooth, location and (if you want call metadata) phone and notification access on Admin. On Android 12+ grant nearby-device advertising permission on NAV. Select lightweight vector map on NAV if it has no internet. Start Dashboard first, then start demo sharing on Admin while stationary. Stop demo before setting a real destination.

The selected bonded Admin connects to an encrypted write characteristic on the dashboard's advertised BLE service. On the Admin, five logical packet channels prioritize GPS and maneuver state, route window, call state, music metadata and surrounding roads. GATT writes are acknowledged; large messages are fragmented, and urgent messages preempt bulk data between fragments. The receiver merges state and animates locally. GPS comes exclusively from Admin. Route calculation and rerouting use the existing independent OSRM driving route; nearby roads are OSM context, not an offline routing graph. Geometry windows and nearby roads update separately; the full route is archived on Admin, not transferred in its entirety to NAV in this prototype. No video is transferred in BLE mode.

If BLE fails on either phone, select Classic Bluetooth on both. Wi-Fi remains optional. Android phone BLE peripheral support, paired address interoperability, actual latency and power use are not proven by the JVM tests. The outgoing call label relies on explicit dialer notification evidence; connection timing requires confirmed call evidence. Some dialers may provide incomplete data.

## Bench test plan
- Demo: confirm route, movement, music, incoming call and connected timer while intercom plays music.
- Real route while parked: choose a coordinate and confirm the first maneuver appears without waiting for a Maps notification. Ensure GPS and route state show accurately.
- With both phones stationary, compare BLE and Classic Bluetooth. Disconnect and reconnect; verify route and call state recover and missing GPS is identified. Verify no unrelated bonded peer can send data.
- Test incoming and outgoing calls with intercom, answer/end, confirm map stays visible; repeat with the primary screen locked.
- For a safe controlled ride, record GPS sample-to-display latency, missed updates, frame rate and primary battery drain per hour. Compare equal durations with matching screen, cellular and intercom settings.
- Do not interact with the display while riding. Use signs and road conditions over app guidance, especially because the default routing service uses a driving profile.
