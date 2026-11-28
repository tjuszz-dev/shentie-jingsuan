import SwiftUI

@main
struct ShenTieJingSuanApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}

struct ContentView: View {
    @AppStorage("homeStation") private var homeStation: String = "白银路"
    @AppStorage("workStation") private var workStation: String = "陕西南路"
    @AppStorage("fareCommute") private var fareCommute: Int = 8
    @AppStorage("hasActivePass") private var hasActivePass: Bool = false
    @AppStorage("remainingRides") private var remainingRides: Int = 45
    @AppStorage("expiryDate") private var expiryDate: String = "2026-12-31"

    private var previewSummary: PlanSummary {
        var sample: [TripEntry] = []
        var idx = 0
        for day in 1...22 {
            let ds = String(format: "2026-12-%02d", day)
            sample.append(TripEntry(id: idx, date: ds, time: "08:00", from: homeStation, to: workStation, fare: fareCommute)); idx += 1
            sample.append(TripEntry(id: idx, date: ds, time: "18:00", from: workStation, to: homeStation, fare: fareCommute)); idx += 1
        }
        let ap = hasActivePass ? ActivePassInfo(tierRides: 45, price: 210, remainingRides: remainingRides, activatedDate: "2026-12-01", expiryDate: expiryDate) : nil
        return SwiftMetroPlanner.solve(trips: sample, activePass: ap)
    }

    var body: some View {
        TabView {
            NavigationStack {
                Form {
                    Section("最优省钱结论") {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(previewSummary.recommendPass ? "推荐购买计次票 · 月省 \(Int(previewSummary.saved)) 元" : "推荐直接刷普通乘车码")
                                .font(.headline)
                                .foregroundStyle(.blue)
                            Text("计次票方案：\(Int(previewSummary.optimalComboCost)) 元 ｜ 普通码(含满90九折)：\(Int(previewSummary.pureNormalCost)) 元")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }
                    }
                    Section("通勤路线与单程票价") {
                        TextField("居住站", text: $homeStation)
                        TextField("办公站", text: $workStation)
                        Stepper("单程票价：\(fareCommute) 元", value: $fareCommute, in: 3...15)
                    }
                }
                .navigationTitle("申铁精算")
            }
            .tabItem { Label("精算", systemImage: "function") }

            NavigationStack {
                Form {
                    Section("当前持有计次票与错刷纠偏") {
                        Toggle("已持有生效中的 45 次票", isOn: $hasActivePass)
                        if hasActivePass {
                            Stepper("当前剩余次数：\(remainingRides) 次", value: $remainingRides, in: 0...90)
                            TextField("到期日 (YYYY-MM-DD)", text: $expiryDate)
                            Button("错刷了计次票 / 临时多坐1趟 (余次-1)") {
                                if remainingRides > 0 { remainingRides -= 1 }
                            }
                            if let url = URL(string: "shmetro://") {
                                Link("⚡ 一键唤起 Metro 大都会亮码", destination: url)
                            }
                        }
                    }
                }
                .navigationTitle("跟票纠偏")
            }
            .tabItem { Label("跟票纠偏", systemImage: "ticket") }
        }
    }
}
