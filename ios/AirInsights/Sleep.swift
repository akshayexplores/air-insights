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
    var body: some View {
        ScrollView {
            if let night = health.metrics.sleep[date.day] {
                let bands = Stage.allCases.filter { band in night.parts.contains { $0.stage == band } }
                VStack(spacing:16) {
                    Text(date,format:.dateTime.weekday().month().day())
                    Text(minutes(night.asleep)).font(.largeTitle)
                    Text("Recorded asleep").font(.caption)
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
            } else { Text("No sleep shared for this date.").padding() }
        }.navigationTitle("Sleep stages")
    }
}
