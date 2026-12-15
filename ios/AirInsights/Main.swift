import SwiftUI

@main
struct AirInsightsApp: App {
    @StateObject var health = Health()
    @StateObject var log = Journal()
    @Environment(\.scenePhase) var phase
    var body: some Scene {
        WindowGroup {
            TabView {
                NavigationStack { Today() }.tabItem { Label("Today", systemImage: "sun.max") }
                NavigationStack { Training() }.tabItem { Label("Train", systemImage: "figure.run") }
                NavigationStack { History() }.tabItem { Label("Calendar", systemImage: "calendar") }
                NavigationStack { Insights() }.tabItem { Label("Insights", systemImage: "chart.xyaxis.line") }
            }
            .preferredColorScheme(.dark).tint(.mint)
            .environmentObject(health).environmentObject(log)
            .task { await health.refresh() }
            .onChange(of: phase) { _, next in if next == .active { Task { await health.refresh() } } }
        }
    }
}

extension View {
    func panel() -> some View {
        padding().frame(maxWidth: .infinity,alignment:.leading)
            .background(Color(red:0.085,green:0.125,blue:0.15),in: RoundedRectangle(cornerRadius:20))
    }
}

func value(_ n:Int?) -> String { n.map { String($0) } ?? "—" }
func minutes(_ duration:Double) -> String {
    let m = Int(duration/60)
    return m < 60 ? "\(m) min" : "\(m/60)h \(m%60)m"
}

struct Today: View {
    @EnvironmentObject var health: Health
    @EnvironmentObject var log: Journal
    @AppStorage("goal") var goal = 480
    @AppStorage("sport") var sport = 0
    @AppStorage("level") var level = 1
    @State var player = false
    @State var info = false
    var body: some View {
        let date = Date().day
        let low = log.entry(date).energy == "Low"
        let s = health.metrics.scores(on:date,goal:goal,low:low)
        let scene = low || (s.recovery ?? 100) < 50 ? "mist" : (s.strain ?? 0) >= 15 ? "ember" : (s.sleep ?? 100) < 80 ? "tide" : "ridge"
        ZStack {
            GeometryReader { proxy in
                Image(scene).resizable().scaledToFill().frame(width:proxy.size.width,height:proxy.size.height).clipped()
            }.ignoresSafeArea()
            LinearGradient(colors:[.black.opacity(0.52),.black.opacity(0.14),.black.opacity(0.9),.black],
                           startPoint:.top,endPoint:.bottom).ignoresSafeArea()
            ScrollView {
                VStack(spacing:20) {
                    Text("AIR INSIGHTS").tracking(4)
                    Text(date,format:.dateTime.weekday().day().month()).font(.caption)
                    HStack(spacing:18) {
                        NavigationLink { Insights() } label: { Dial(label:"Recovery",score:s.recovery.map { Double($0) },color:.mint) }
                        NavigationLink { SleepView(date: date) } label: { Dial(label:"Sleep",score:s.sleep.map { Double($0) },color:.cyan) }
                        NavigationLink { Insights() } label: { Dial(label:"Strain",score:s.strain,color:.orange) }
                    }.buttonStyle(.plain)
                    Button { info = true } label: {
                        ZStack(alignment:.top) {
                            GaugeArc().stroke(.white.opacity(0.35),lineWidth:1)
                            GaugeArc().trim(from:0,to:CGFloat(s.readiness ?? 0)/100)
                                .stroke(.white,style:StrokeStyle(lineWidth:5,lineCap:.round))
                            VStack {
                                Text(value(s.readiness)).font(.system(size:62,weight:.light))
                                Text("READINESS").font(.caption).tracking(2)
                            }.padding(.top,37)
                        }.frame(height:150).padding(.horizontal).shadow(radius:4)
                    }.buttonStyle(.plain).padding(.top,20)
                    if !health.connected || health.issue != nil {
                        if let issue = health.issue { Text(issue).font(.callout).multilineTextAlignment(.center) }
                        Button("Connect Apple Health") { Task { await health.refresh(request:true) } }
                            .buttonStyle(.bordered).disabled(health.busy)
                    } else if health.busy { ProgressView() }
                    else {
                        Text(s.readiness == nil ? "Learning your baseline" : (s.readiness ?? 0) < 50 ? "A lighter day" : "Find your rhythm")
                            .font(.system(.title,design:.serif))
                    }
                    Button("Start session") { player = true }.buttonStyle(.borderedProminent).tint(Color(red:1,green:0.86,blue:0.64)).foregroundStyle(.black).controlSize(.large)
                    Text("Energy").font(.caption)
                    HStack {
                        ForEach(["Low","Steady","High"],id:\.self) { name in
                            let chosen = log.entry(date).energy == name
                            Button(name) { log.update(date) { $0.energy = chosen ? nil : name } }
                                .buttonStyle(.bordered).tint(chosen ? Color.mint : Color.secondary)
                        }
                    }
                    NavigationLink("Daily habits") { Habits(date:date) }.buttonStyle(.bordered)
                }.padding(20)
            }.refreshable { await health.refresh() }
        }
        .sheet(isPresented:$player) { Session(sport:sport,level:level) }
        .alert("Readiness estimate",isPresented:$info) {
            Button("Close",role:.cancel) {}
        } message: {
            Text("Start with recovery. Subtract rounded strain and 10 for Low energy. Missing adjustments are skipped. Sparse pulse data may overstate readiness. A planning estimate only.")
        }
    }
}

struct GaugeArc: Shape {
    func path(in rect:CGRect) -> Path {
        var p = Path()
        p.move(to:CGPoint(x:0,y:76))
        p.addQuadCurve(to:CGPoint(x:rect.width,y:76),control:CGPoint(x:rect.midX,y:-52))
        return p
    }
}

struct Dial: View {
    var label:String
    var score:Double?
    var color:Color
    var body: some View {
        VStack {
            ZStack {
                Circle().trim(from:0,to:0.8).stroke(.white.opacity(0.24),lineWidth:2).rotationEffect(.degrees(126))
                Circle().trim(from:0,to:CGFloat((score ?? 0)/(label == "Strain" ? 21 : 100))*0.8)
                    .stroke(color,lineWidth:3).rotationEffect(.degrees(126))
                Text(score.map { String(format:label == "Strain" ? "%.1f":"%.0f",$0) } ?? "—").font(.title)
            }.aspectRatio(1,contentMode:.fit).frame(maxWidth:100)
            Text(label).font(.subheadline)
        }
    }
}

struct Insights: View {
    @EnvironmentObject var health: Health
    @EnvironmentObject var log: Journal
    @AppStorage("goal") var goal = 480
    @State var date = Date().day
    @State private var editingGoal = false
    @State private var proposedGoal = 480
    var body: some View {
        let m = health.metrics
        let s = m.scores(on:date,goal:goal,low:log.entry(date).energy == "Low")
        ScrollView {
            VStack(spacing:16) {
                DatePicker("Day",selection:$date,in:Date().day.shifted(-27)...Date(),displayedComponents:.date)
                Button("Connect Apple Health") { Task { await health.refresh(request:true) } }.disabled(health.busy)
                if let issue = health.issue { Text(issue).font(.caption) }
                NavigationLink { SleepView(date:date) } label: {
                    LabeledContent("Sleep stages", value:m.sleep[date.day].map { minutes($0.asleep) } ?? "—").panel()
                }
                VStack(spacing:12) {
                    LabeledContent("Sleep score",value:s.sleep.map { "\($0) / 100" } ?? "—")
                    LabeledContent("Recovery",value:value(s.recovery))
                    LabeledContent("Resting bpm",value:value(m.pulse[date.day].map { Int($0.rounded()) }))
                    LabeledContent("HRV · SDNN (ms)",value:value(m.hrv[date.day].map { Int($0.rounded()) }))
                    LabeledContent("Strain",value:s.strain.map { String(format:"%.1f / 21",$0) } ?? "—")
                    LabeledContent("Pulse recorded",value:minutes(Double(s.recorded)*60))
                    DisclosureGroup("How scores work") {
                        Text("Recovery uses 40% HRV, 30% resting pulse and 30% sleep score. Your heart baseline is the median of at least five recorded days in the prior two weeks. One available heart signal shares equal weight with sleep. Strain weights minutes above resting pulse, with ten sampled minutes required. These estimates depend on coverage.").font(.callout)
                    }
                    if s.limited && s.recovery != nil {
                        Text("Limited recovery · one heart signal").font(.caption).foregroundStyle(.orange)
                    }
                    if s.sparseStrain {
                        Text("Under 12 hours recorded · strain may be low").font(.caption).foregroundStyle(.orange)
                    } else if s.strain == nil {
                        Text("Strain needs resting pulse and ten minutes of readings.").font(.caption).foregroundStyle(.secondary)
                    }
                }.panel()
                Button {
                    proposedGoal = goal
                    editingGoal = true
                } label: {
                    HStack {
                        Text("Sleep goal")
                        Spacer()
                        Text(minutes(Double(goal)*60))
                        Image(systemName:"pencil")
                    }.panel()
                }
                .sheet(isPresented:$editingGoal) {
                    NavigationStack {
                        Form {
                            Stepper(minutes(Double(proposedGoal)*60),value:$proposedGoal,in:360...600,step:15)
                            Text("Saving recalculates sleep and recovery scores, including earlier nights.")
                                .font(.footnote)
                        }
                        .navigationTitle("Sleep goal")
                        .toolbar {
                            ToolbarItem(placement:.cancellationAction) {
                                Button("Cancel") { editingGoal = false }
                            }
                            ToolbarItem(placement:.confirmationAction) {
                                Button("Save") {
                                    goal = proposedGoal
                                    editingGoal = false
                                }.disabled(goal == proposedGoal)
                            }
                        }
                    }
                }
                FitnessCard(window:m.vo2)
                Text("Workouts").font(.title2)
                let workouts = m.workouts.filter { $0.start.day == date.day }
                if workouts.isEmpty { Text("No workouts shared").foregroundStyle(.secondary) }
                ForEach(workouts) { workout in
                    let rates = m.beats(from:workout.start,to:workout.end)
                    VStack {
                        LabeledContent(workout.title,value:minutes(workout.duration))
                        if let km = workout.km { LabeledContent("Distance",value:String(format:"%.2f km",km)) }
                        if let peak = rates.max() {
                            LabeledContent("Average · peak bpm",value:"\(Int(rates.reduce(0,+)/Double(rates.count))) · \(Int(peak))")
                        }
                    }.panel()
                }
                NavigationLink("Daily habits") { Habits(date:date) }
            }.padding()
        }.navigationTitle("Insights").refreshable { await health.refresh() }
    }
}
