import Foundation
import HealthKit
import Combine

@MainActor
final class Health: ObservableObject {
    @Published private(set) var metrics = Metrics()
    @Published private(set) var busy = false
    @Published private(set) var issue: String?
    @Published var connected = UserDefaults.standard.bool(forKey: "requested")
    private let store = HKHealthStore()
    private let sleep = HKObjectType.categoryType(forIdentifier: .sleepAnalysis)!
    private let pulse = HKObjectType.quantityType(forIdentifier: .restingHeartRate)!
    private let hrv = HKObjectType.quantityType(forIdentifier: .heartRateVariabilitySDNN)!
    private let heart = HKObjectType.quantityType(forIdentifier: .heartRate)!
    private let exercise = HKObjectType.workoutType()
    private let cardioFitness = HKObjectType.quantityType(forIdentifier: .vo2Max)!

    func refresh(request: Bool = false) async {
        guard !busy, request || connected else { return }
        guard HKHealthStore.isHealthDataAvailable() else { issue = "Apple Health is unavailable."; return }
        busy = true
        defer { busy = false }
        issue = nil
        do {
            if request {
                let types: Set<HKObjectType> = [sleep, pulse, hrv, heart, exercise, cardioFitness]
                try await store.requestAuthorization(toShare: [], read: types)
                connected = true
                UserDefaults.standard.set(true, forKey: "requested")
            }
            let end = Date()
            let from = end.day.shifted(-28)
            let predicate = HKQuery.predicateForSamples(withStart: from, end: end, options: [.strictStartDate, .strictEndDate])
            var missing = false
            func fetch(_ type: HKSampleType) async -> [HKSample] {
                do { return try await samples(type, predicate: predicate) }
                catch { missing = true; return [] }
            }
            let stages = await fetch(sleep).compactMap { item -> Segment? in
                guard let sample = item as? HKCategorySample else { return nil }
                let band: Stage
                switch sample.value {
                case HKCategoryValueSleepAnalysis.awake.rawValue: band = .awake
                case HKCategoryValueSleepAnalysis.asleepREM.rawValue: band = .rem
                case HKCategoryValueSleepAnalysis.asleepCore.rawValue: band = .light
                case HKCategoryValueSleepAnalysis.asleepDeep.rawValue: band = .deep
                case HKCategoryValueSleepAnalysis.asleepUnspecified.rawValue: band = .other
                default: return nil
                }
                return Segment(start: sample.startDate, end: sample.endDate, stage: band,
                               source: sample.sourceRevision.source.bundleIdentifier)
            }
            let bpm = HKUnit.count().unitDivided(by: .minute())
            let resting = average(await fetch(pulse), unit: bpm)
            let variability = average(await fetch(hrv), unit: .secondUnit(with: .milli))
            let rates = average(await fetch(heart), unit: bpm, byMinute: true)
            let unit = HKUnit.literUnit(with: .milli).unitDivided(by: .gramUnit(with: .kilo))
                .unitDivided(by: .minute())
            let vo2Samples = await fetch(cardioFitness).compactMap { item -> (Date, Double)? in
                guard let sample = item as? HKQuantitySample, sample.quantity.is(compatibleWith: unit) else { return nil }
                return (sample.startDate, sample.quantity.doubleValue(for: unit))
            }
            let vo2 = VO2Window(vo2Samples, through: end)
            let workouts = await fetch(exercise).compactMap { item -> Workout? in
                guard let workout = item as? HKWorkout else { return nil }
                let title: String
                switch workout.workoutActivityType {
                case .running: title = "Running"
                case .walking: title = "Walking"
                case .cycling: title = "Cycling"
                case .soccer: title = "Football"
                case .swimming: title = "Swimming"
                case .traditionalStrengthTraining, .functionalStrengthTraining: title = "Strength"
                case .yoga: title = "Yoga"
                default: title = "Workout"
                }
                let distance = workout.totalDistance?.doubleValue(for: .meter())
                return Workout(id: workout.uuid, title: title, start: workout.startDate, end: workout.endDate,
                               duration: workout.duration, km: distance.map { $0 / 1000 })
            }
            metrics = Metrics(sleep: Night.byDay(stages), pulse: resting, hrv: variability, minutes: rates,
                              workouts: workouts.sorted { $0.start > $1.start }, vo2: vo2)
            if missing { issue = "Some readings could not be loaded. Unlock your iPhone and refresh." }
            else if stages.isEmpty && resting.isEmpty && rates.isEmpty && variability.isEmpty && workouts.isEmpty && vo2.days == 0 {
                issue = "No readings shared. Check your sources and access in Apple Health."
            }
        } catch { issue = "Could not connect. Check Apple Health permissions." }
    }

    private func samples(_ type: HKSampleType, predicate: NSPredicate) async throws -> [HKSample] {
        try await withCheckedThrowingContinuation { continuation in
            let query = HKSampleQuery(sampleType: type, predicate: predicate,
                                      limit: HKObjectQueryNoLimit, sortDescriptors: nil) { _, result, error in
                if let error { continuation.resume(throwing: error) }
                else { continuation.resume(returning: result ?? []) }
            }
            store.execute(query)
        }
    }

    private func average(_ samples: [HKSample], unit: HKUnit, byMinute: Bool = false) -> [Date: Double] {
        var buckets = [Date: (sum: Double, count: Double)]()
        for case let item as HKQuantitySample in samples {
            let value = item.quantity.doubleValue(for: unit)
            guard value.isFinite, value > 0 else { continue }
            let key = byMinute ? Date(timeIntervalSince1970: floor(item.startDate.timeIntervalSince1970 / 60) * 60) : item.startDate.day
            let old = buckets[key] ?? (0,0)
            buckets[key] = (old.0 + value, old.1 + 1)
        }
        return buckets.mapValues { $0.sum / $0.count }
    }
}
