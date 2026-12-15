import SwiftUI

struct Entry: Codable {
    var energy:String?
    var habits:[String:Bool] = [:]
    var completed:String?
}

struct Diary: Codable {
    var entries:[String:Entry] = [:]
    var goals:[String:String] = [:]
    var fitness: FitnessProfile?
}

@MainActor
final class Journal: ObservableObject {
    @Published private(set) var data = Diary()
    @Published var failed = false
    private let folder = URL.applicationSupportDirectory.appendingPathComponent("AirLog")
    private var file:URL { folder.appendingPathComponent("days.json") }

    init() {
        if FileManager.default.fileExists(atPath:file.path) {
            do { data = try JSONDecoder().decode(Diary.self,from:Data(contentsOf:file)) }
            catch { failed = true }
        }
    }
    private func key(_ date:Date) -> String { let c = Calendar.current.dateComponents([.year,.month,.day],from:date); return "\(c.year ?? 0)-\(c.month ?? 0)-\(c.day ?? 0)" }
    func entry(_ date:Date) -> Entry { data.entries[key(date)] ?? Entry() }
    func update(_ date:Date, _ action:(inout Entry)->Void) {
        action(&data.entries[key(date),default:Entry()])
        save()
    }
    func goal(_ name:String,_ value:String) { data.goals[name] = value; save() }
    func setFitness(_ profile: FitnessProfile?) { data.fitness = profile; save() }
    private func save() {
        do {
            var dir = folder
            try FileManager.default.createDirectory(at:dir,withIntermediateDirectories:true)
            var attributes = URLResourceValues()
            attributes.isExcludedFromBackup = true
            try dir.setResourceValues(attributes)
            try JSONEncoder().encode(data).write(to:file,options:[.atomic,.completeFileProtection])
            failed = false
        } catch { failed = true }
    }
    var streak:Int {
        var date = Date().day
        if entry(date).completed == nil { date = date.shifted(-1) }
        var count = 0
        while entry(date).completed != nil && count < data.entries.count { count += 1; date = date.shifted(-1) }
        return count
    }
}

struct Habits: View {
    let date:Date
    @EnvironmentObject var log: Journal
    let items = [
        ("Morning light","You spent time outside during the first hour after waking."),
        ("Caffeine after lunch","You had a caffeinated drink after lunch."),
        ("Movement","You took a walk or practised a sport today."),
        ("Late meal","You ate within two hours of bedtime."),
        ("Alcohol","You had an alcoholic drink today."),
        ("Screen-free wind down","You put screens away for the last half hour before bed.")
    ]
    var body: some View {
        List {
            Text(date,format:.dateTime.weekday().month().day())
            if log.failed { Text("Local log unavailable. Check storage and unlock your phone.") }
            ForEach(items.indices,id:\.self) { i in
                let name = items[i].0
                let goal = log.data.goals[name] ?? "Just track"
                let actual = log.entry(date).habits[name]
                DisclosureGroup {
                    Text(items[i].1).font(.callout)
                    Picker("Expected",selection:Binding(get:{ goal },set:{ log.goal(name,$0) })) {
                        ForEach(["Just track","Yes","No"],id:\.self) { Text($0) }
                    }
                    Picker("Actual",selection:Binding(get:{ actual.map { $0 ? "Yes":"No" } ?? "Clear" },set:{ answer in
                        log.update(date) { $0.habits[name] = answer == "Clear" ? nil : answer == "Yes" }
                    })) {
                        ForEach(["Clear","Yes","No"],id:\.self) { Text($0) }
                    }.pickerStyle(.segmented)
                } label: {
                    let answer = actual.map { $0 ? "Yes":"No" } ?? "—"
                    HStack {
                        Text(name)
                        Spacer()
                        Text(answer).font(.caption)
                        if actual != nil && goal != "Just track" {
                            Image(systemName: goal == answer ? "checkmark.circle.fill":"minus.circle")
                                .foregroundStyle(goal == answer ? Color.mint : Color.orange)
                        }
                    }.contentShape(Rectangle())
                }
            }
        }.navigationTitle("Daily habits")
    }
}

struct History: View {
    @State var date = Date().day
    @EnvironmentObject var log: Journal
    var body: some View {
        ScrollView {
            VStack(spacing:16) {
                Text("\(log.streak) day streak").font(.title2)
                DatePicker("Date",selection:$date,in:...Date(),displayedComponents:.date).datePickerStyle(.graphical)
                Text(log.entry(date).completed ?? "No completed session")
                NavigationLink("Daily habits") { Habits(date:date) }
                NavigationLink("Sleep stages") { SleepView(date:date) }
            }.padding()
        }.navigationTitle("Calendar")
    }
}
