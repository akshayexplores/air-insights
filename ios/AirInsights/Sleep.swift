import SwiftUI

extension Stage {
    var color:Color {
        switch self {
        case .awake: return .orange
        case .light: return .indigo
        case .rem: return .cyan
        case .deep: return .blue
        case .other: return .mint
        }
    }
}

struct SleepView: View {
    let date:Date
    @EnvironmentObject var health: Health
    @State var selection:Segment?
    @AppStorage("goal") var goal = 480
    var body: some View {
        ScrollView {
            if let night = health.metrics.sleep[date.day] {
                let bands = Stage.allCases.filter { band in night.parts.contains { $0.stage == band } }
                VStack(spacing:16) {
                    Text(date,format:.dateTime.weekday().month().day())
                    HStack {
                        VStack {
                            Text(minutes(night.asleep)).font(.title)
                            Text("Recorded asleep").font(.caption)
                        }.frame(maxWidth:.infinity)
                        Divider().frame(height:36)
                        VStack {
                            Text(night.components(goalMinutes:goal).map { "\($0.score) / 100" } ?? "—").font(.title)
                            Text("Sleep score").font(.caption)
                        }.frame(maxWidth:.infinity)
                    }
                    Canvas { context,size in
                        let pitch = size.height / CGFloat(bands.count)
                        var previous:CGPoint?
                        for item in night.parts {
                            let row = CGFloat(bands.firstIndex(of:item.stage) ?? 0)
                            let x = item.start.timeIntervalSince(night.start) / night.span * size.width
                            let w = item.length / night.span * size.width
                            let y = pitch * (row+0.5)
                            if let previous, abs(previous.x-x) < 0.0001 {
                                var path = Path()
                                path.move(to:previous)
                                path.addLine(to:CGPoint(x:x,y:y))
                                context.stroke(path,with:.color(.secondary),lineWidth:1)
                            }
                            let rect = CGRect(x:x,y:y-7,width:max(1,w),height:14)
                            context.fill(Path(roundedRect:rect,cornerRadius:3),with:.color(item.stage.color))
                            if item.start == selection?.start { context.stroke(Path(rect),with:.color(.white),lineWidth:2) }
                            previous = CGPoint(x:x+w,y:y)
                        }
                    }.frame(height:175).contentShape(Rectangle())
                    .overlay {
                        GeometryReader { g in
                            Color.clear.contentShape(Rectangle()).onTapGesture { point in
                                let instant = night.start.addingTimeInterval(night.span * point.x / g.size.width)
                                selection = night.parts.first { $0.start <= instant && instant < $0.end }
                            }
                        }
                    }
                    HStack { Text(night.start,style:.time); Spacer(); Text(night.end,style:.time) }.font(.caption)
                    if let s = selection {
                        Text("\(s.stage.rawValue) · \(s.start.formatted(date:.omitted,time:.shortened)) – \(s.end.formatted(date:.omitted,time:.shortened)) · \(minutes(s.length))").font(.callout)
                    }
                    ForEach(bands,id:\.self) { band in
                        let length = night.parts.filter { $0.stage == band }.reduce(0) { $0 + $1.length }
                        HStack {
                            Text(band.rawValue).frame(width:80,alignment:.leading)
                            ProgressView(value:min(1,length/night.span)).tint(band.color)
                            Text("\(Int((length/night.span*100).rounded()))%").font(.caption)
                            Text(minutes(length)).frame(width:78,alignment:.trailing)
                        }
                    }
                    if night.span-night.covered >= 60 { Text("Missing · " + minutes(night.span-night.covered)) }
                }.panel().padding()
                if let factors = night.components(goalMinutes:goal) {
                    Contributors(factors:factors).panel().padding(.horizontal)
                } else {
                    Text("Scoring needs at least 95% coverage.").font(.caption).foregroundStyle(.secondary)
                }
            } else { Text("No sleep shared for this date.").padding() }
            DebtCard(date:date,debt:health.metrics.debt(through:date,goal:goal)).panel().padding()
        }.navigationTitle("Sleep stages")
    }
}

private struct Contributors: View {
    let factors: SleepComponents
    var body: some View {
        VStack(spacing:14) {
            progress("Goal met", factors.goal, .mint)
            progress("Efficiency", factors.efficiency, .cyan)
            progress("Continuity", factors.continuity, .indigo)
            DisclosureGroup("How sleep is scored") {
                Text("Goal progress caps at 100%. Multiply it by 60 points plus up to 25 for efficiency and 15 for continuity. Efficiency compares sleep with all recorded time. Continuous stretches of at least 20 minutes get full credit. Shorter ones get proportional credit. Wakes and gaps break a stretch. Stage changes keep it going.")
                    .font(.callout)
            }
        }
    }
    private func progress(_ name: String, _ amount: Double, _ color: Color) -> some View {
        HStack {
            Text(name).frame(width:94,alignment:.leading)
            ProgressView(value:amount).tint(color)
            Text(amount.formatted(.percent.precision(.fractionLength(0))))
                .monospacedDigit().frame(width:58,alignment:.trailing)
        }
    }
}

private struct DebtCard: View {
    let date: Date
    let debt: SleepDebt
    var body: some View {
        let largest = max(1, debt.differences.compactMap { $0 }.map { abs($0) }.max() ?? 0)
        VStack(alignment:.leading,spacing:12) {
            HStack {
                Text("Sleep debt").font(.headline)
                Spacer()
                Text("\(debt.count)/7 nights").font(.caption).foregroundStyle(.secondary)
            }
            if let total = debt.minutes {
                Text(minutes(Double(total)*60)).font(.largeTitle)
            } else {
                Text("Needs five scored nights").foregroundStyle(.secondary)
            }
            HStack(spacing:6) {
                ForEach(debt.differences.indices,id:\.self) { index in
                    let amount = debt.differences[index]
                    let day = date.day.shifted(index - 6)
                    VStack {
                        ZStack {
                            Rectangle().fill(Color.secondary.opacity(0.4)).frame(height:1)
                            if let amount {
                                let height = max(2,32*abs(amount)/largest)
                                Capsule().fill(amount > 0 ? Color.orange : Color.mint)
                                    .frame(width:13,height:height)
                                    .offset(y:amount > 0 ? height/2 : -height/2)
                            } else {
                                Text("—").foregroundStyle(.secondary)
                            }
                        }.frame(height:70)
                        Text(day,format:.dateTime.day()).font(.caption)
                    }.frame(maxWidth:.infinity)
                        .accessibilityElement(children:.ignore)
                        .accessibilityLabel(day.formatted(date:.abbreviated,time:.omitted))
                        .accessibilityValue(amount.map {
                            minutes(abs($0)*60) + ($0 > 0 ? " below goal" : " over goal")
                        } ?? "Missing")
                }
            }
            HStack {
                Label("Below goal", systemImage:"arrow.down").foregroundStyle(.orange)
                Spacer()
                Label("Goal or more", systemImage:"arrow.up").foregroundStyle(.mint)
            }.font(.caption)
            DisclosureGroup("How nights balance") {
                Text("Longer nights offset shorter ones across the seven dates ending here. Missing nights are skipped. Debt stops at zero. This planning estimate uses your saved goal.").font(.callout)
            }
        }
    }
}
