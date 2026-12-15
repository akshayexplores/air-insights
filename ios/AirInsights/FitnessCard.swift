import SwiftUI

struct FitnessCard: View {
    let window: VO2Window
    @EnvironmentObject var log: Journal
    @State private var editing = false
    @State private var draftAge = 0
    @State private var draftReference = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Fitness age").font(.headline)
                Spacer()
                Button {
                    draftAge = log.data.fitness?.age ?? 0
                    draftReference = log.data.fitness?.reference.rawValue ?? ""
                    editing = true
                } label: {
                    Label(log.data.fitness == nil ? "Set up" : "Edit", systemImage: "pencil")
                }
            }
            Text("Last 28 days through today · \(window.days) with VO₂ max")
                .font(.caption).foregroundStyle(.secondary)
            if let vo2 = window.median {
                if let profile = log.data.fitness, let band = profile.reference.band(for: vo2) {
                    HStack(alignment: .top) {
                        VStack(alignment: .leading) {
                            Text("\(profile.age)").font(.title)
                            Text("Your age").font(.caption)
                        }
                        Spacer()
                        VStack(alignment: .trailing) {
                            Text(band.label).font(.title2).foregroundStyle(.mint)
                            Text("VO₂ comparison · " + profile.reference.rawValue).font(.caption)
                        }
                    }
                } else {
                    Text("Choose your age and a reference group to compare.").font(.callout)
                }
                LabeledContent("Median VO₂ max", value: String(format: "%.1f mL/kg/min", vo2))
            } else {
                ProgressView(value: Double(window.days), total: 3).tint(.mint)
                Text("Needs three days of VO₂ max. Check Cardio Fitness in Apple Health and allow read access.")
                    .font(.callout)
            }
            Text("Approximate fitness comparison only. This does not measure biological age.")
                .font(.caption).foregroundStyle(.secondary)
            DisclosureGroup("How the comparison works") {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Each recorded day counts once. We take the median of daily VO₂ max medians, then find the nearest decade in the 2015 FRIEND US treadmill study. Ties use the older group. Watch estimates can differ from laboratory measurements.")
                        .font(.callout)
                    if let profile = log.data.fitness {
                        Text(profile.reference.rawValue + " · reference medians in mL/kg/min")
                            .font(.caption).foregroundStyle(.secondary)
                        ForEach(0..<6, id: \.self) { index in
                            let reference = profile.reference.medians[index]
                            let match = window.median.flatMap { profile.reference.band(for: $0) }
                            let highlighted = match == .decade(20 + 10 * index)
                            HStack {
                                Text("\(20 + 10 * index)s")
                                ProgressView(value: reference, total: 50)
                                    .tint(highlighted ? Color.mint : Color.secondary)
                                Text(String(format: "%.1f", reference)).monospacedDigit()
                            }.font(.caption)
                        }
                    }
                    if let source = URL(string: "https://pmc.ncbi.nlm.nih.gov/articles/PMC4919021/") {
                        Link("FRIEND study · Table 3", destination: source)
                    }
                }.padding(.top, 10)
            }
            if log.failed {
                Text("Unable to save changes on this iPhone.").font(.caption).foregroundStyle(.orange)
            }
        }
        .panel()
        .sheet(isPresented: $editing) { editor }
    }

    private var editor: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Your current age", selection: $draftAge) {
                        Text("Choose").tag(0)
                        ForEach(20..<80, id: \.self) { age in Text("\(age)").tag(age) }
                    }
                    Picker("Reference group", selection: $draftReference) {
                        Text("Choose").tag("")
                        ForEach(FitnessReference.allCases, id: \.self) { group in
                            Text(group.rawValue).tag(group.rawValue)
                        }
                    }
                } footer: {
                    Text("Optional and stored on this iPhone. The study covers ages 20–79. Update your age manually each year.")
                }
                if log.data.fitness != nil {
                    Button("Clear age and reference", role: .destructive) {
                        log.setFitness(nil)
                        editing = false
                    }
                }
            }
            .navigationTitle("Fitness age")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { editing = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        guard let group = FitnessReference(rawValue: draftReference),
                              let profile = FitnessProfile(age: draftAge, reference: group) else { return }
                        log.setFitness(profile)
                        editing = false
                    }.disabled(!(20...79).contains(draftAge) || draftReference.isEmpty)
                }
            }
        }
    }
}
