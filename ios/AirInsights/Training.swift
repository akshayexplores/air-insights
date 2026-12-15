import SwiftUI

private let names = ["Calisthenics","Running","Football"]
private let symbols = ["figure.strengthtraining.traditional","figure.run","soccerball"]
private let durations = [25,35,45]
private let routines = [
    ["Air squat","Push-up","Glute bridge","Bird dog","Reverse lunge"],
    ["Easy jog","Steady run","Quick steps","Steady run","Recovery jog"],
    ["Inside touches","Sole rolls","Close dribble","Cone weave","Pull back"]
]

struct Training: View {
    @AppStorage("sport") var sport = 0
    @AppStorage("level") var level = 1
    @State var player = false
    var body: some View {
        ScrollView {
            VStack(spacing:18) {
                ForEach(names.indices,id:\.self) { i in
                    Button { sport = i } label: {
                        HStack {
                            Label(names[i],systemImage:symbols[i])
                            Spacer()
                            if sport == i { Image(systemName:"checkmark.circle.fill") }
                        }.panel()
                    }.foregroundStyle(sport == i ? Color.mint : Color.white)
                }
                Picker("Intensity",selection:$level) {
                    Text("Beginner").tag(0)
                    Text("Moderate").tag(1)
                    Text("Advanced").tag(2)
                }.pickerStyle(.segmented)
                Text("\(durations[level])s work · \(60-durations[level])s rest")
                Button("Start 20 minutes") { player = true }.buttonStyle(.borderedProminent)
                Text("3 min warm-up · 3 rounds · 2 min cool-down").font(.caption)
                ForEach(0..<5,id:\.self) { i in
                    Text(routines[sport][i]).panel()
                }
            }.padding()
        }.navigationTitle("Choose your sport")
            .sheet(isPresented:$player) { Session(sport:sport,level:level) }
    }
}

struct Session: View {
    let sport:Int
    let level:Int
    @State var elapsed = 0
    @State var skipped = false
    @State var paused = false
    @EnvironmentObject var log: Journal
    @Environment(\.scenePhase) var phase
    @Environment(\.dismiss) var dismiss
    var body: some View {
        let index = elapsed/60
        let work = (3...17).contains(index) ? durations[level] : 45
        let current = elapsed%60
        let drill = index < 3 ? ["Easy march","Overhead reach","Hip hinge"][index] :
            index >= 18 ? "Easy march" : routines[sport][(index-3)%5]
        VStack(spacing:24) {
            if elapsed >= 1200 {
                Text(skipped ? "Partial session" : "Session complete").font(.title)
                if log.failed { Text("Could not save this session.") }
            } else {
                Text("\(index+1) / 20")
                Image(systemName:symbols[sport]).font(.largeTitle)
                Text(current >= work ? "Rest" : drill).font(.title)
                Text("\((current >= work ? 60 : work)-current)s").font(.system(size:72)).monospacedDigit()
                ProgressView(value:Double(elapsed)/1200)
                Button(paused ? "Resume" : "Pause") { paused.toggle() }.buttonStyle(.borderedProminent)
                Button("Skip exercise") {
                    if current < work { skipped = true }
                    elapsed = (index+1)*60
                }
            }
            Button(elapsed >= 1200 ? "Done" : "Leave session") { dismiss() }
        }.padding()
        .interactiveDismissDisabled()
        .onChange(of:phase) { _, next in if next != .active { paused = true } }
        .onChange(of:elapsed) { _, new in
            if new == 1200 && !skipped { log.update(Date()) { $0.completed = names[sport] } }
        }
        .task(id:paused) {
            while !paused && elapsed < 1200 {
                do { try await Task.sleep(for:.seconds(1)) } catch { return }
                if !paused && elapsed < 1200 { elapsed += 1 }
            }
        }
    }
}
