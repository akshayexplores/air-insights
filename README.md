# Air Insights

See how you slept, understand recovery and strain, and plan a 20-minute workout. Air Insights processes your readings locally. No subscription, account, cloud backend, advertising or AI service is required. Android has no internet permission.

[Explore Air Insights](https://air-insights.gigglyoffer6.chatgpt.site/) · [Download the Android APK](https://github.com/akshayexplores/air-insights/releases/download/v0.4.0/Air-Insights-0.4.0.apk) · [iPhone developer preview](ios/README.md) · [Release files and checksums](https://github.com/akshayexplores/air-insights/releases/tag/v0.4.0)

![Air Insights on Android with sample readings](docs/assets/social.png)

## Get started

**Android 9 and newer** · Install the signed APK from Releases. The public app uses `dev.airinsights.app`. It installs alongside development builds (`dev.airinsights`) with its own local storage. It cannot import their settings or logs. Keep the old app installed if you still need that history.

**iOS 17 and newer** · The [SwiftUI and HealthKit project](ios/) supports sleep, recovery, strain, readiness, fitness comparisons, habits and training. The Xcode project and simulator build are for development. Installation on a physical iPhone requires a Mac, Xcode and a signing team with HealthKit support. There is no public signed iPhone installer yet.

**Your data source** · Let a compatible app write records to Android Health Connect or Apple Health. In Air Insights, grant read access to the measurements you want. Different sources share different records. Training and journaling work independently of a wearable.

## Using the Android app

- Tap a score for its inputs, recent chart and date controls. Tap ⓘ next to a heading for a scrollable explanation. Tap or slide across the sleep timeline for the stage, times and duration. Gaps stay blank. The striped range shows the 25th to 75th percentile of each stage’s share of the full session, using at least five fully staged nights from the preceding 14 days. A narrow range appears as a line. Tap Sleep goal to edit in 15-minute steps. Only Save changes your goal, which also recalculates historic scores and sleep debt.
- Start session opens today’s saved 20-minute workout immediately. In Train, choose Calisthenics, Running, or Football (soccer). Use the sliders next to Choose your sport to customize and save a level, work interval and five drills separately for each sport. The default is Moderate unless a level was saved previously. The schedule repeats three practice days with easy sessions between them. The timer pauses when the app loses focus.
- A day has one local log entry. Finishing all 20 work intervals counts for the streak. Skipping a rest is fine. Skipping a work interval leaves the session partial. Manually logged sessions count as complete. Today can still be in progress if you trained yesterday. Rest days do not earn a streak day. Future previews use the current sport and plan.
- Insights opens the weekly overview, Sleep patterns, Performance, Journal, Health monitor, Energy & sleep and Fitness age. In Journal, tap a habit to see what counts and set a target. Log Yes, No or Skip to see how your answer compares with that target. A day on the overview opens its calendar history. Today also has a rest toggle and energy check-in.

## Home-screen widgets

Long-press a blank spot on the home screen, choose Widgets, then find Air Insights. Today (4 × 2) includes the three rings. Compact (4 × 1) shows the three numbers. Readiness (4 × 2) shows the same arc as Today. All three use a single system-shaped outline over the daily scene. Supported launchers also offer pinning from the settings gear inside Air Insights. Tap the background to open Today, or a score to see its chart.

Anyone who sees the home screen can see the scores. Air Insights saves a local copy of the latest four scores, the scene and the last successful sync time for the widgets. These preferences are excluded from Android backup. The settings gear opens Health Connect. Under Home screen, Scores updated gives the last app refresh time. Your tracker may have synced earlier. Yesterday's scores clear on the next widget refresh.

Widget refresh follows the app by default. To allow updates with the app closed, choose **Allow background refresh** under the gear on a supported device. Installed widgets request an hourly refresh of sleep, heart rate, resting pulse and HRV. Android controls the timing. Missing records stay blank. See [Health Connect background access](https://developer.android.com/health-and-fitness/health-connect/read-data) and [Android widget updates](https://developer.android.com/develop/ui/views/appwidgets/advanced).

## How the scores work

The app reads Health Connect on launch, resume, manual refresh and authorized widget refresh. The app pages through up to 29 days to cover the previous night at the edge of the 28-date display. All authorized writers are eligible. For daily heart measures and individual pulse minutes, the source with the most samples wins. Highly overlapping workout copies are collapsed. Device-specific attribution isn't guaranteed. Times follow the current local zone. The app does not write to Health Connect. Local preferences hold your plan, training, energy, optional fitness profile and journal. Uninstalling or clearing app storage erases local logs.

| Feature | Calculation and limits |
| --- | --- |
| Sleep | Longest session per wake date. Asleep time counts recorded sleep stages, including unspecified sleep. Scoring requires 95% known coverage. The score is min(1, asleep / goal) × (60 + 25 × efficiency + 15 × continuity), rounded once. Efficiency is asleep time divided by known time. Continuity weights each uninterrupted stretch by its share of total sleep, with proportional credit until 20 minutes. A stage change preserves the stretch. Wake time or a gap ends it. Goal completion is displayed separately. Naps are excluded. |
| Sleep patterns | The suggested bedtime uses median wake time minus the sleep goal and typical recorded awake time. At least 5 scored nights in 14 and consistent wake times are required. Sleep debt is the net shortfall across the last 7 nights, floored at zero. A minute over goal offsets a minute under. It needs at least 5 scored nights and excludes missing nights. The separate 14-night balance can also show a surplus. These are comparisons with your goal, not measurements of physiological sleep need. |
| Recovery | At least five prior daily readings in 14 days establish each median baseline. The 0–100 components use 65 + 100 × log(today's HRV / baseline), 65 − 4 × pulse change in bpm, and sleep score. Components are bounded, then weighted 40/30/30. If resting pulse lacks a comparison, sufficiently sampled overnight pulse can substitute. If only one cardiovascular signal qualifies it shares equal weight with sleep and the estimate is labeled limited. No score from sleep alone. |
| Readiness | The central arc estimates the rest of today starting with recovery. Subtract the nearest whole point of recorded strain and another 10 for a Low check-in, with a floor of zero. Missing adjustments are skipped, so incomplete data can overstate readiness. No result without recovery. Tap for the breakdown. |
| Strain | The most densely sampled writer supplies each heart-rate minute. Minute averages above reference pulse by 25, 45, 65 or 85 bpm contribute 0.2, 0.6, 1.5 or 3 dose units respectively. Score = 21 × (1 − exp(−dose/110)). Requires 10 sampled minutes. Daily coverage below 12 hours is flagged. Reference order is usual resting, daily resting, usual overnight, then daily overnight. Workout scores use the exercise source and resting pulse. A gap can lower strain. Strength work can be underrepresented. |
| Performance | Compare 7, 14 and 28 days. Paired analysis requires at least 720 pulse minutes per exposure day. Days above median strain are compared to days at or below it, with at least 3 next-day recoveries in each group. The similar-recovery band uses at least six prior days within 10 points. Local time and imported workouts stay separate to reduce duplication. |
| Health monitor | Daily pulse and overnight changes are observations. There is no inference of illness, ECG, blood pressure, oxygen, mental stress or a medical diagnosis from heart rate. Optional Health Connect measurements display only when shared. Workout distance uses non-overlapping, fully contained records from the same source, so gaps can undercount. |
| Energy and Journal | Three low-energy check-ins in seven days prompt a lighter day. Habit comparisons match explicit Yes or No with the next morning and require at least five observations in each group. Associations can reflect other factors. |
| Fitness age | Optional reference for ages 20–79. The app takes the median of daily VO₂ max medians across the last 28 dates, requiring at least three distinct days. Your actual age is for comparison. The closest decade by sex-specific US treadmill medians comes from [FRIEND 2015, Table 3](https://pmc.ncbi.nlm.nih.gov/articles/PMC4919021/). Midpoints go to the older bracket. Beyond the extremes, the app shows the limit. Wearable estimates can differ from laboratory values. This comparison cannot establish biological age. |

Scores are local planning estimates without clinical validation. [Google Health](https://support.google.com/googlehealth/answer/14236513?hl=en) uses its own sleep model. Air Insights reads [Health Connect sessions and stages](https://developer.android.com/health-and-fitness/health-connect/experiences/sleep) and computes a separate score. The available records, goal and algorithm can all change results. Check source coverage before comparing days. See the [iOS guide](ios/README.md) for HealthKit differences.

## Research map

Public product references informed the design and feature review. The daily emphasis and metric drill-downs draw on [Oura app navigation](https://support.ouraring.com/hc/en-us/articles/360058599753-How-to-Use-the-Oura-App), [sleep debt](https://support.ouraring.com/hc/en-us/articles/46233324892691-Sleep-Debt) and [Oura tags](https://support.ouraring.com/hc/en-us/articles/360038676993-Using-Tags). The recovery and performance review included [WHOOP strain](https://www.whoop.com/us/en/thelocker/strain-coach/), [habit impacts](https://support.whoop.com/s/article/Recovery-Insights) and [Healthspan](https://support.whoop.com/s/article/Healthspan-WHOOP-Age-Pace-of-Aging-Guide). [Oura cardiovascular age](https://support.ouraring.com/hc/en-us/articles/28451491040019) depends on a pulse waveform. Air Insights does not infer arterial age from ordinary heart rate. See [Android's record types](https://developer.android.com/health-and-fitness/health-connect/data-types) for permission mapping.

The broader GitHub search surfaced hundreds of candidates. The following shortlist was reviewed at documentation level with selected implementation checks. This list is for reference. Only selected code paths were checked.

- [OpenStrap/analytics](https://github.com/OpenStrap/analytics)
- [Paari/fitbit-health-explorer](https://github.com/Paari/fitbit-health-explorer)
- [peol-13/unicum](https://github.com/peol-13/unicum)
- [Yannam-Builds/Ironlog](https://github.com/Yannam-Builds/Ironlog)
- [sayed0am/unstrap](https://github.com/sayed0am/unstrap)
- [gdorgian/aura](https://github.com/gdorgian/aura)
- [openathleteorg/openathlete](https://github.com/openathleteorg/openathlete)
- [DuarteSantos8/openGym](https://github.com/DuarteSantos8/openGym)
- [CodeWithCJ/SparkyFitness](https://github.com/CodeWithCJ/SparkyFitness)
- [Gonbei774/CalisthenicsMemory](https://github.com/Gonbei774/CalisthenicsMemory)
- [SamR1/FitTrackee](https://github.com/SamR1/FitTrackee)
- [Aura-healthcare/hrv-analysis](https://github.com/Aura-healthcare/hrv-analysis)
- [MBombeck/HealthLog](https://github.com/MBombeck/HealthLog)
- [WildeBeast2521/kalimory](https://github.com/WildeBeast2521/kalimory)
- [DanielJamesTronca/SleepChartKit](https://github.com/DanielJamesTronca/SleepChartKit)
- [jovandeginste/workout-tracker](https://github.com/jovandeginste/workout-tracker)
- [mcnaveen/health-connect-webhook](https://github.com/mcnaveen/health-connect-webhook)
- [dayoonkwon/BioAge](https://github.com/dayoonkwon/BioAge)

## Build and test

Use JDK 17 and Android SDK Platform 36. Run `./gradlew assembleDebug testDebugUnitTest lintDebug`. The APK is at `app/build/outputs/apk/debug/app-debug.apk`. Test fixtures stay outside the APK. Use a personal device with Health Connect to verify which records your tracker and sync configuration provide.


To build the static landing page locally, serve the `docs` directory with `python3 -m http.server 8000 --directory docs`. No JavaScript build is needed.

## License and contributions

Air Insights is available under the [MIT License](LICENSE). Third-party software retains its own licenses. See the [Android notices](app/src/main/assets/NOTICE.txt) and the [font licenses](docs/fonts/). Contributions and bug reports are welcome. Please use synthetic records and keep private health data out of issues and screenshots.
