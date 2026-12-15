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
