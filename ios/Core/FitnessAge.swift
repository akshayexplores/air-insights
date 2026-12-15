import Foundation

// FRIEND treadmill CPX reference, Table 3, 50th percentile (mL/kg/min).
// https://pmc.ncbi.nlm.nih.gov/articles/PMC4919021/
enum FitnessReference: String, Codable, CaseIterable {
    case men = "Men", women = "Women"

    var medians: [Double] {
        switch self {
        case .men: return [48.0, 42.4, 37.8, 32.6, 28.2, 24.4]
        case .women: return [37.6, 30.2, 26.7, 23.4, 20.0, 18.3]
        }
    }

    func band(for vo2: Double) -> FitnessBand? {
        guard vo2.isFinite, vo2 > 0 else { return nil }
        let values = medians
        if vo2 > values[0] { return .above }
        if vo2 < values[5] { return .below }
        // Use strict comparison to assign exact midpoints to the older group.
        for index in 0..<5 {
            let midpoint = (values[index] + values[index + 1]) / 2
            if vo2 > midpoint + 1e-12 { return .decade(20 + 10 * index) }
        }
        return .decade(70)
    }
}

struct FitnessProfile: Codable {
    let age: Int
    let reference: FitnessReference

    init?(age: Int, reference: FitnessReference) {
        guard (20...79).contains(age) else { return nil }
        self.age = age
        self.reference = reference
    }
}

enum FitnessBand: Equatable {
    case above, below, decade(Int)
    var label: String {
        switch self {
        case .above: return "Above 20s median"
        case .below: return "Below 70s median"
        case .decade(let decade): return "\(decade)s"
        }
    }
}

struct VO2Window {
    let days: Int
    let median: Double?

    init(_ samples: [(Date, Double)] = [], through now: Date = Date()) {
        let start = now.day.shifted(-27)
        let valid = samples.filter { date, value in
            date >= start && date <= now && value.isFinite && value > 0
        }
        let daily = Dictionary(grouping: valid, by: { $0.0.day })
            .values.compactMap { Self.median(of: $0.map { $0.1 }) }
        days = daily.count
        median = days >= 3 ? Self.median(of: daily) : nil
    }

    private static func median(of values: [Double]) -> Double? {
        guard !values.isEmpty else { return nil }
        let sorted = values.sorted()
        let index = sorted.count / 2
        if !sorted.count.isMultiple(of: 2) { return sorted[index] }
        return sorted[index - 1] / 2 + sorted[index] / 2
    }
}
