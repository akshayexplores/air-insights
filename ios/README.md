# Air Insights for iPhone

This native SwiftUI edition supports iOS 17 or newer. It reads records from Apple Health using HealthKit. Any app or wearable that writes these supported records can be a source. For the training timer, calendar and daily habits, you can skip Health access.

## Build from source

Install full Xcode 16 or later, select it in Xcode Settings under Locations, and install [XcodeGen](https://github.com/yonaskolb/XcodeGen). From the repository root run

```sh
cd ios
brew install xcodegen
swift test
xcodegen generate
open AirInsights.xcodeproj
```

Select the **AirInsights** scheme. For a physical iPhone, choose a signing team that supports HealthKit, replace the bundle identifier with your own unique identifier and retain the HealthKit capability under Signing & Capabilities. Select your device and run. An unsigned build cannot be installed by downloading it to an iPhone. Public installation requires a signed distribution path such as TestFlight or the App Store.

For an unsigned simulator build from the generated project, run

```sh
xcodebuild -project AirInsights.xcodeproj -scheme AirInsights -configuration Release \
  -destination 'generic/platform=iOS Simulator' -derivedDataPath build \
  CODE_SIGNING_ALLOWED=NO build
```

The Swift package contains only the analytics tests. The Xcode project includes those same core calculations plus the native app.

## Inside the app

- In Today, choose **Connect Apple Health**. Grant only the read permissions you want. Apple Health can return an empty result for either missing records or withheld access. Pull down to refresh.
- Tap Sleep to inspect the stage timeline. Apple Core maps to Light. Unspecified sleep remains unstaged. In-bed intervals are excluded. The longest recorded sleep by asleep time per wake date wins. Adjacent intervals come from one source and are grouped when gaps are at most 90 minutes. Sleep scoring requires at least 95% time coverage.
- The sleep score is goal completion capped at 100%, multiplied by 60 + 25 × efficiency + 15 × continuity. Efficiency is asleep time divided by all known time. Continuity weights each uninterrupted stretch by its share of total sleep and gives proportional credit until it reaches 20 minutes. Stage changes preserve a stretch, while gaps or awake periods end it. The final score is rounded once. The goal percentage is shown separately.
- Sleep debt uses the seven dates through the chosen night. The net shortfall is the sum of goal minus recorded sleep for each scored night, floored at zero. Longer nights offset shorter nights. At least five scored nights are required. Missing or incomplete nights are excluded from the total and the count is shown.
- In Insights, tap Sleep goal to edit the duration. Only Save updates the goal. Cancel or dismiss the sheet to discard changes.
- Recovery uses resting pulse, the Apple Health SDNN measure of heart rate variability and the sleep score. Apple Health HRV measurements differ from the RMSSD readings on Android. Each baseline uses the median of at least five prior days in the last 14 days, excluding the chosen date. Recovery needs scored sleep and at least one comparable heart signal. If only one heart signal qualifies, it shares equal weight with sleep.
- Strain uses the same recorded-minute dose curve as Android. It requires resting heart rate and at least ten sampled minutes. Workout pulse summaries use minute means in the workout window. Sparse pulse sampling limits both calculations. Under 12 recorded hours, including partial days, a note flags that strain may be underestimated.
- Readiness subtracts rounded strain and ten points for a Low energy check-in from recovery, skipping missing adjustments. Scores are planning estimates only. They are sensitive to gaps, device differences and duplicate source records.
- Train includes a 20-minute routine for calisthenics, running and football with beginner, moderate and advanced interval lengths. Leaving the foreground pauses the timer. Skipped work intervals do not count toward the streak. Calendar shows one completed session per day.
- Tap a daily habit to see its definition, set the expected answer and record Yes or No. Clear removes that date’s answer. Expectations apply across dates.

## Fitness age

Open **Insights → Fitness age → Set up**. Saving your current age (20–79) and a reference group (Men or Women) is optional. The profile stays in the protected local journal. Use Edit to update your age or clear both fields. Clearing the profile leaves Apple Health records untouched.

Give Air Insights read access to VO₂ max in Apple Health. If you installed an earlier build, choose **Connect Apple Health** again to request this additional type. The app passively uses existing measurements. It requires at least three distinct dates with positive, finite VO₂ max readings in the last 28 local dates through today. A missing result can mean insufficient samples or withheld access. Each day contributes its median, and the comparison uses the median of those daily values.

The card compares your recorded age with the decade whose VO₂ max median is nearest, using the sex-specific 50th percentiles in [FRIEND 2015, Table 3](https://pmc.ncbi.nlm.nih.gov/articles/PMC4919021/). Ties go to the older group. Values outside the reference medians show “Above 20s median” or “Below 70s median.” This US treadmill study provides an approximate fitness reference. Wearable estimates can differ from lab measurements. The result does not measure biological age.

## Privacy and current limits

The app reads up to 28 prior days plus today. HealthKit samples stay in memory. There is no account, network client, analytics SDK or HealthKit write operation. The local journal uses file protection and is excluded from backup. App preferences store sport, interval level, sleep goal and whether Health access has been requested. Deleting the app removes its local log.

This initial iOS implementation has a smaller scope than Android. It does not include Android widgets, custom exercise substitutions or background refresh. Verify HealthKit permissions and actual data on an iPhone before distribution.
