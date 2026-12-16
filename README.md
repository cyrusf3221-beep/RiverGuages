# River Gauges

An Android app and Home screen widget for two USGS gauges in New York:

- **Cattaraugus Creek at Gowanda** (04213500)
- **Salmon River at Pineville** (04250200)

For each it shows flow (cfs), high or low water against the long-term record for today's date, water temperature (tap to switch °F/°C), turbidity (FNU) with a rough visibility estimate, whether the gauge is reporting properly, and the last day's flow as a curve. It refreshes every 30 minutes in the background.

Data comes from the USGS Water Services API. All values are provisional. The Salmon River gauge does not measure turbidity.

## Build it from your phone (GitHub does the work)

1. Make a free account at github.com and create a new repository named `RiverGauges` (Private is fine).
2. Put this project's files in it, keeping the folder structure (including the hidden `.github` folder).
3. Open the repository's **Actions** tab. The "Build APK" workflow runs on its own after each upload; you can also press **Run workflow**. It takes about 5 minutes.
4. Open **Releases** → **latest** and download `RiverGauges.apk`.
5. Open the file on your phone. Android asks you to let your browser or Files app **Install unknown apps**: allow it, then tap **Install**.
6. Open River Gauges once, then add the widget: hold an empty spot on the Home screen → **Widgets** → **River Gauges**.

## Build it on a computer

Open this folder in Android Studio, connect your phone with USB debugging on, and press **Run**.

## Gauge status words

| Word | Meaning |
|---|---|
| Live | Flow, temperature (and turbidity where measured) reported within 8 hours, flow within 3 |
| Nh late | Last flow reading is N hours old |
| Offline | No flow reading in 8 hours |
| Ice | USGS marks the readings as ice affected |
| Fault | USGS marks an equipment or site problem |
| Partial | A sensor (temperature or turbidity) is not reporting |
| Nh old | Your phone has not refreshed in N hours (not the gauge's fault) |

## High and low water

Today's flow is compared with USGS daily percentiles for this calendar day: above the 90th is **High water**, 75th–90th **Above normal**, 25th–75th **Normal**, 10th–25th **Below normal**, below the 10th **Low water**.

## Visibility

A rule of thumb, not a measurement: about 10 ft at 1 FNU, 3 ft at 5 FNU, under a foot past 25 FNU (inches ≈ 120 × FNU^-0.75).
