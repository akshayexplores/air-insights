import XCTest
@testable import AirCore

final class MetricsTests: XCTestCase {
    let today = Date().day
    func segment(_ start: Int, _ end: Int, _ stage: Stage, _ origin: String = "A") -> Segment {
        Segment(start: today.addingTimeInterval(Double(start)*3600),
                end: today.addingTimeInterval(Double(end)*3600), stage: stage, source: origin)
    }
    func testSleepDoesNotDoubleCountOrBridgeDevices() {
        let nights = Night.byDay([segment(-1,3,.light), segment(2,6,.deep), segment(5,7,.light,"B")])
        XCTAssertEqual(nights[today]?.asleep, 7*3600)
    }
    func testGapsSuppressScoring() {
        let metrics = Metrics(sleep: Night.byDay([segment(-1,2,.light),segment(3,7,.deep)]))
        XCTAssertNil(metrics.scores(on: today, goal: 480, low: false).sleep)
    }
    func testPersonalBaselineAndLoad() {
        var metrics = Metrics(sleep: Night.byDay([segment(-1,7,.light)]))
        XCTAssertNil(metrics.scores(on: today, goal: 480, low: false).recovery)
        for i in 0...5 {
            metrics.pulse[today.shifted(-i)] = 58
            metrics.hrv[today.shifted(-i)] = 50
        }
        let ordinary = metrics.scores(on: today, goal: 480, low: false)
        XCTAssertEqual(ordinary.recovery, 76)
        XCTAssertNil(ordinary.strain)
        for i in 0..<60 { metrics.minutes[today.addingTimeInterval(Double(i)*60)] = 146 }
        let busy = metrics.scores(on: today, goal: 480, low: true)
        XCTAssertEqual(busy.readiness, 49)
    }
}

extension MetricsTests {
    private func piece(_ first: Int, _ last: Int, _ stage: Stage = .light) -> Segment {
        Segment(start:today.addingTimeInterval(Double(first)*60),
                end:today.addingTimeInterval(Double(last)*60),stage:stage,source:"Test")
    }

    func testStagesContinueSleepButWakesAndGapsBreakIt() {
        let full = Night(parts:[piece(0,10),piece(10,20,.deep)]).components(goalMinutes:20)
        XCTAssertEqual(full?.score, 100)
        XCTAssertEqual(full?.continuity, 1)
        let gap = Night(parts:[piece(0,10),piece(11,21)]).components(goalMinutes:20)
        XCTAssertEqual(gap?.efficiency, 1)
        XCTAssertEqual(gap?.continuity, 0.5)
        XCTAssertEqual(gap?.score, 93)
        let wake = Night(parts:[piece(0,10),piece(10,11,.awake),piece(11,21)]).components(goalMinutes:20)
        XCTAssertEqual(wake?.goal, 1)
        XCTAssertEqual(wake?.efficiency, 20.0 / 21)
        XCTAssertEqual(wake?.score, 91)
    }

    func testInvalidNightsAndCoverageBoundary() {
        XCTAssertNil(Night(parts:[]).components(goalMinutes:480))
        XCTAssertNil(Night(parts:[piece(0,20,.awake)]).components(goalMinutes:480))
        XCTAssertNil(Night(parts:[piece(3,0)]).components(goalMinutes:480))
        XCTAssertNil(Night(parts:[piece(0,100)]).components(goalMinutes:0))
        XCTAssertNil(Night(parts:[piece(0,20),piece(10,100)]).components(goalMinutes:480))
        XCTAssertNil(Night(parts:[piece(0,20),piece(26,100)]).components(goalMinutes:100))
        XCTAssertEqual(Night(parts:[piece(0,20),piece(25,100)]).components(goalMinutes:100)?.score,95)
    }

    func testMedianIgnoresOutlierAndExcludesCurrentDay() {
        var readings: [Date:Double] = [today: 400, today.shifted(-15):1]
        for (i,v) in [50,55,60,65,350].enumerated() {
            readings[today.shifted(-i-1)] = Double(v)
        }
        XCTAssertEqual(Metrics.baseline(readings,date:today),60)
        readings[today.shifted(-14)] = 58
        XCTAssertEqual(Metrics.baseline(readings,date:today),59)
        readings[today.shifted(-1)] = .nan
        readings[today.shifted(-2)] = -1
        XCTAssertNil(Metrics.baseline(readings,date:today))
    }

    func testDebtUsesFiveScoredDatesAndCreditsLongerSleep() {
        var metrics = Metrics()
        for ago in [0,1,2,3,7] { metrics.sleep[today.shifted(-ago)] = Night(parts:[piece(0,450)]) }
        metrics.sleep[today.shifted(-5)] = Night(parts:[piece(0,20),piece(100,460)])
        let tooFew = metrics.debt(through:today,goal:480)
        XCTAssertEqual(tooFew.count,4)
        XCTAssertNil(tooFew.minutes)
        metrics.sleep[today.shifted(-6)] = Night(parts:[piece(0,540)])
        let partial = metrics.debt(through:today,goal:480)
        XCTAssertEqual(partial.count,5)
        XCTAssertEqual(partial.minutes,60)
        XCTAssertEqual(partial.differences.first ?? nil,-60)
        metrics.sleep[today.shifted(-4)] = Night(parts:[piece(0,570)])
        XCTAssertEqual(metrics.debt(through:today,goal:480).minutes,0)
    }

    func testSleepQualityAndSignalCoverageFlowIntoRecovery() {
        var metrics = Metrics(sleep:[today:Night(parts:[piece(0,240),piece(240,360,.awake),piece(360,600)])])
        for ago in 0...5 { metrics.pulse[today.shifted(-ago)] = 55 }
        for i in 0..<10 { metrics.minutes[today.addingTimeInterval(Double(i)*60)] = 65 }
        let scores = metrics.scores(on:today,goal:480,low:false)
        XCTAssertEqual(scores.sleep,95)
        XCTAssertEqual(scores.recovery,80)
        XCTAssertEqual(scores.limited,true)
        XCTAssertEqual(scores.sparseStrain,true)
    }
}

extension MetricsTests {
    func testVO2UsesThreeDistinctRecentDatesAndIgnoresInvalidValues() {
        let now = today.addingTimeInterval(4200)
        var samples: [(Date, Double)] = [
            (today, 31), (today, 39), (today.shifted(-1), 38),
            (today.shifted(-28), 50), (today.shifted(-2), -1),
            (today.shifted(-3), 0), (today.shifted(-4), .nan),
            (today.shifted(-5), .infinity), (now.addingTimeInterval(1), 60)
        ]
        let partial = VO2Window(samples, through: now)
        XCTAssertEqual(partial.days, 2)
        XCTAssertNil(partial.median)
        samples.append((today.shifted(-27), 26))
        let eligible = VO2Window(samples, through: now)
        XCTAssertEqual(eligible.days, 3)
        XCTAssertEqual(eligible.median, 35)
    }

    func testVO2DailyMedianPreventsHighFrequencyDaysFromDominating() {
        var samples: [(Date, Double)] = (0..<15).map { _ in (today, 20.0) }
        samples += [(today.shifted(-1), 36), (today.shifted(-2), 40), (today.shifted(-3), 45)]
        XCTAssertEqual(VO2Window(samples, through: today).median, 38)
    }

    func testFitnessReferenceMediansAndOlderTies() {
        for reference in FitnessReference.allCases {
            for index in 0..<6 {
                let x = reference.medians[index]
                XCTAssertEqual(reference.band(for:x), .decade(20 + 10*index))
                if index < 5 {
                    let mid = (x + reference.medians[index+1])/2
                    XCTAssertEqual(reference.band(for:mid), .decade(30 + 10*index))
                    XCTAssertEqual(reference.band(for:mid + 0.01), .decade(20 + 10*index))
                }
            }
        }
        XCTAssertEqual(FitnessReference.women.band(for: 34), .decade(20))
        XCTAssertEqual(FitnessReference.men.band(for: 34), .decade(50))
        XCTAssertEqual(FitnessReference.men.band(for: 45.2), .decade(30))
    }

    func testFitnessLimitsAndOptionalProfile() {
        XCTAssertNil(FitnessProfile(age:19,reference:.men))
        XCTAssertNil(FitnessProfile(age:80,reference:.women))
        XCTAssertEqual(FitnessProfile(age:20,reference:.women)?.age,20)
        XCTAssertEqual(FitnessProfile(age:79,reference:.men)?.age,79)
        XCTAssertEqual(FitnessReference.men.band(for: 48.1), .above)
        XCTAssertEqual(FitnessReference.men.band(for: 24.3), .below)
        XCTAssertEqual(FitnessReference.women.band(for: 37.7), .above)
        XCTAssertEqual(FitnessReference.women.band(for: 18.2), .below)
        XCTAssertNil(FitnessReference.women.band(for: 0))
        XCTAssertNil(FitnessReference.men.band(for: .nan))
    }
}
