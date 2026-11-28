# Privacy

Bus Arrivals has no accounts, no ads and no analytics, and collects nothing about you. This page lists everything the app sends over the network and why.

## Your location

If you allow it, the app uses your location to centre the map and list the stops nearest you. Your location is used on the phone only and is never sent anywhere. You can use the app without it: the map starts in Central and you can move it yourself.

## What the app asks for over the network

| Server | What for | What it can see |
|---|---|---|
| `data.etabus.gov.hk` (KMB/LWB) and `rt.data.gov.hk` (Citybus), Hong Kong Government open data | Arrival times and route lists | The stops and routes you look at, and your IP address |
| `mapapi.geodata.gov.hk`, Lands Department | Map tiles | The area of the map you view, and your IP address |
| `hkbus.robcloud.org`, served by Cloudflare | The daily list of every bus stop | Your IP address, once a day |
| `hkbus.robcloud.org` (a copy of the latest release details), then `api.github.com` if that fails, and `github.com` | Checking for and downloading app updates | Your IP address, when the app checks (every few hours) |

Each request goes straight from your phone to that server. These services keep their own logs under their own policies; the app adds no identifiers of its own.

## Feedback

If you choose About → Send feedback, the app opens your own email app with a message to `busarrivals@robcloud.org` containing what you wrote plus the app version, phone model, Android version and language settings. You see all of it and nothing is sent until you press send in your email app. The app itself sends nothing.

## On the phone

Your settings, favourite stops and buses, and the stop and route lists are stored in the app's private storage. Android's own backup can include your settings and favourites (not the downloaded lists). Uninstalling the app deletes everything.

## Permissions

- **Location** (optional): nearest stops, as above.
- **Notifications** (optional): arrival alerts and update notices.
- **Install apps**: only when you choose to install an update from inside the app.

## Contact

Questions or problems: open an issue at [github.com/hkrob/busArrivals](https://github.com/hkrob/busArrivals/issues).

---

# 私隱政策

「巴士到站」沒有帳戶、沒有廣告、沒有分析追蹤，亦不會收集任何關於你的資料。

- **位置**（可選）：只在手機上用來把地圖移到你所在之處及列出最近的巴士站，絕不會傳送到任何地方。
- **網絡要求**：到站時間及路線來自政府開放數據（九巴／龍運、城巴）；地圖來自地政總署；每日巴士站列表來自 `hkbus.robcloud.org`（經 Cloudflare）；更新資料來自 `hkbus.robcloud.org` 或 GitHub，更新檔來自 GitHub。這些伺服器會看到你的 IP 地址及你查看的巴士站、路線或地圖範圍，應用程式不會加入任何識別資料。
- **提供意見**：只有在你選擇「關於 → 提供意見」時，應用程式才會開啟你自己的電郵應用程式，預備寄到 `busarrivals@robcloud.org`，內容包括你寫的意見、應用程式版本、手機型號、Android 版本及語言設定。你按下傳送之前不會寄出任何資料。
- **手機上的資料**：設定、收藏及下載的列表儲存在應用程式的私人空間；Android 備份只包括設定及收藏。解除安裝會刪除所有資料。
