import Foundation

extension Date {
    var day: Date { Calendar.current.startOfDay(for: self) }
    func shifted(_ count: Int) -> Date {
        Calendar.current.date(byAdding: .day, value: count, to: self) ?? self
    }
}

enum Stage: String, CaseIterable {
    case awake = "Awake", rem = "REM", light = "Light", deep = "Deep", other = "Unstaged"
}

struct Segment {
    let start: Date
    var end: Date
    let stage: Stage
    let source: String
    var length: Double { end.timeIntervalSince(start) }
}

struct Night {
    let parts: [Segment]
    var start: Date { parts[0].start }
    var end: Date { parts[parts.count - 1].end }
    var span: Double { end.timeIntervalSince(start) }
    var asleep: Double { parts.filter { $0.stage != .awake }.reduce(0) { $0 + $1.length } }
    var covered: Double { parts.reduce(0) { $0 + $1.length } }

    // Never splice one device's sleep samples into another device's session.
    static func byDay(_ samples: [Segment]) -> [Date: Night] {
        var result = [Date: Night]()
        for source in Dictionary(grouping: samples, by: { $0.source }).keys.sorted() {
            var run = [Segment]()
            func finish() {
                guard let last = run.last else { return }
                let key = last.end.day
                let night = Night(parts: run)
                if night.asleep > (result[key]?.asleep ?? 0) { result[key] = night }
                run.removeAll()
            }
            for piece in samples.filter({ $0.source == source }).sorted(by: { $0.start < $1.start }) {
                guard piece.length > 0 else { continue }
                if let last = run.last {
                    if piece.start.timeIntervalSince(last.end) > 5400 { finish() }
                    else if piece.start <= last.end {
                        guard piece.end > last.end else { continue }
                        if piece.stage == last.stage { run[run.count - 1].end = piece.end }
                        else { run.append(Segment(start: last.end, end: piece.end, stage: piece.stage, source: source)) }
                        continue
                    }
                }
                run.append(piece)
            }
            finish()
        }
        return result
    }
}

struct Workout: Identifiable {
    let id: UUID
    let title: String
    let start: Date
    let end: Date
    let duration: Double
    let km: Double?
}

struct Metrics {
    var sleep: [Date: Night] = [:]
    var pulse: [Date: Double] = [:]
    var hrv: [Date: Double] = [:]
    var minutes: [Date: Double] = [:]
    var workouts: [Workout] = []

    static func baseline(_ values: [Date: Double], date: Date) -> Double? {
        let window = (1...14).compactMap { values[date.day.shifted(-$0)] }
        return window.count >= 5 ? window.reduce(0,+) / Double(window.count) : nil
    }

    func beats(from start: Date, to end: Date) -> [Double] {
        minutes.filter { $0.key >= start && $0.key < end }.map { $0.value }
    }

    func scores(on date: Date, goal: Int, low: Bool) -> Scores {
        let day = date.day
        let night = sleep[day]
        var score: Int?
        if let night, night.covered >= night.span * 0.95, goal > 0 {
            score = min(100, Int((night.asleep * 100 / (Double(goal)*60)).rounded()))
        }
        let rest = Self.baseline(pulse, date: day)
        let typical = Self.baseline(hrv, date: day)
        var r: Double?
        var h: Double?
        if let rest, let value = pulse[day] { r = min(100, max(0, 65 - 4 * (value - rest))) }
        if let typical, typical > 0, let value = hrv[day], value > 0 {
            h = min(100, max(0, 65 + 100 * log(value / typical)))
        }
        var recovery: Int?
        if let score {
            if let h, let r {
                recovery = Int((h * 0.4 + r * 0.3 + Double(score) * 0.3).rounded())
            } else if let value = h ?? r {
                recovery = Int(((value + Double(score))/2).rounded())
            }
        }
        let rates = beats(from: day, to: day.shifted(1))
        var strain: Double?
        if let base = rest ?? pulse[day], rates.count >= 10 {
            var load = 0.0
            for value in rates {
                switch value - base {
                case 85...: load += 3
                case 65...: load += 1.5
                case 45...: load += 0.6
                case 25...: load += 0.2
                default: break
                }
            }
            strain = 21 * (1 - exp(-load/110))
        }
        let ready = recovery.map { max(0, $0 - Int((strain ?? 0).rounded()) - (low ? 10 : 0)) }
        return Scores(sleep: score, recovery: recovery, strain: strain, readiness: ready,
                      recorded: rates.count, limited: h == nil || r == nil)
    }
}

struct Scores {
    let sleep: Int?
    let recovery: Int?
    let strain: Double?
    let readiness: Int?
    let recorded: Int
    let limited: Bool
}
