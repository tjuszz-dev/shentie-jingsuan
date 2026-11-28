import Foundation

// 申铁精算 SwiftUI 原生 iOS 核心引擎（可直接拖入 Xcode iOS App 工程编译上架 App Store）

public struct PassTier: Identifiable, Codable {
    public var id: Int { rides }
    public let rides: Int
    public let price: Int
    public var unitPrice: Double { Double(price) / Double(rides) }
}

public let SHANGHAI_TIERS: [PassTier] = [
    PassTier(rides: 35, price: 190),
    PassTier(rides: 45, price: 210),
    PassTier(rides: 60, price: 270),
    PassTier(rides: 90, price: 390)
]

public struct ActivePassInfo: Codable {
    public var tierRides: Int
    public var price: Int
    public var remainingRides: Int
    public var activatedDate: String
    public var expiryDate: String
}

public struct TripEntry: Identifiable {
    public let id: Int
    public let date: String
    public let time: String
    public let from: String
    public let to: String
    public let fare: Int
    public var usePass: Bool = false
    public var skipPassAlert: Bool = false
    public var buyPassTier: Int? = nil
}

public struct PlanSummary {
    public let workdayCount: Int
    public let totalTrips: Int
    public let pureNormalCost: Double
    public let optimalComboCost: Double
    public var saved: Double { max(0, pureNormalCost - optimalComboCost) }
    public let recommendPass: Bool
    public let skipCount: Int
    public let trips: [TripEntry]
}

public enum ShanghaiFareRule {
    public static func fare(forKm km: Double) -> Int {
        switch km {
        case ...4.0: return 3
        case ...8.0: return 4
        case ...12.0: return 5
        case ...16.0: return 6
        case ...23.0: return 7
        case ...30.0: return 8
        case ...40.0: return 9
        case ...50.0: return 10
        default: return 10 + Int(ceil((km - 50.0) / 15.0))
        }
    }
}

public enum SwiftMetroPlanner {
    private static let fmt: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        f.timeZone = TimeZone(identifier: "Asia/Shanghai")
        return f
    }()

    public static func addDays(_ s: String, _ n: Int) -> String {
        guard let d = fmt.date(from: s),
              let next = Calendar.current.date(byAdding: .day, value: n, to: d) else { return s }
        return fmt.string(from: next)
    }

    public static func solve(trips raw: [TripEntry], activePass: ActivePassInfo? = nil) -> PlanSummary {
        let n = raw.count
        var monthAcc: [String: Double] = [:]
        var pureNormal = 0.0
        for t in raw {
            let ym = String(t.date.prefix(7))
            let cur = monthAcc[ym] ?? 0.0
            let c = cur >= 90.0 ? Double(t.fare) * 0.9 : Double(t.fare)
            monthAcc[ym] = cur + c
            pureNormal += c
        }
        pureNormal = (pureNormal * 10).rounded() / 10

        struct Choice {
            let nextIdx: Int
            let tier: PassTier
            let isOwned: Bool
            let used: Set<Int>
            let skipped: Set<Int>
        }

        var dp = Array(repeating: 0, count: n + 1)
        var best = Array<Choice?>(repeating: nil, count: n + 1)

        func evalWindow(startIdx: Int, cap: Int, marginal: Int, tier: PassTier, isOwned: Bool, expDate: String, reqFirst: Bool) -> (Int, Choice)? {
            var win: [Int] = []
            var endW = startIdx
            while endW < n && raw[endW].date <= expDate { win.append(endW); endW += 1 }
            if win.isEmpty { return nil }

            let high = win.filter { raw[$0].fare >= 5 }
            var bestCost = Int.max
            var bestCh: Choice? = nil

            if win.count <= cap {
                bestCost = marginal + dp[endW]
                bestCh = Choice(nextIdx: endW, tier: tier, isOwned: isOwned, used: Set(win), skipped: [])
            } else if high.count <= cap {
                let lowSorted = win.filter { raw[$0].fare < 5 }.sorted { (raw[$0].fare, -$0) > (raw[$1].fare, -$1) }
                let used = Set(high + lowSorted.prefix(cap - high.count))
                var qr = 0
                for idx in startIdx..<endW where !used.contains(idx) { qr += raw[idx].fare }
                bestCost = marginal + qr + dp[endW]
                bestCh = Choice(nextIdx: endW, tier: tier, isOwned: isOwned, used: used, skipped: [])
            }

            if high.count >= cap {
                for p in (cap - 1)..<high.count {
                    let lastIdx = high[p]
                    var used: Set<Int> = [lastIdx]
                    let pool: [Int]
                    let need: Int
                    if reqFirst {
                        if high[0] != startIdx { continue }
                        used.insert(startIdx)
                        pool = p > 1 ? Array(high[1..<p]) : []
                        need = cap - 2
                    } else {
                        pool = p > 0 ? Array(high[0..<p]) : []
                        need = cap - 1
                    }
                    if need < 0 || pool.count < need { continue }
                    let sortedPool = pool.sorted { raw[$0].fare != raw[$1].fare ? raw[$0].fare > raw[$1].fare : $0 < $1 }
                    for k in 0..<need { used.insert(sortedPool[k]) }

                    var qr = 0
                    var skipped: Set<Int> = []
                    for idx in startIdx...lastIdx where !used.contains(idx) {
                        qr += raw[idx].fare
                        if raw[idx].fare >= 5 { skipped.insert(idx) }
                    }
                    let tot = marginal + qr + dp[lastIdx + 1]
                    if tot < bestCost {
                        bestCost = tot
                        bestCh = Choice(nextIdx: lastIdx + 1, tier: tier, isOwned: isOwned, used: used, skipped: skipped)
                    }
                }
            }
            if let ch = bestCh { return (bestCost, ch) }
            return nil
        }

        if n > 0 {
            for i in stride(from: n - 1, through: 0, by: -1) {
                var minC = raw[i].fare + dp[i + 1]
                var ch: Choice? = nil
                if raw[i].fare >= 5 {
                    let exp = addDays(raw[i].date, 30)
                    for tier in SHANGHAI_TIERS {
                        if let (c, obj) = evalWindow(startIdx: i, cap: tier.rides, marginal: tier.price, tier: tier, isOwned: false, expDate: exp, reqFirst: true), c < minC {
                            minC = c; ch = obj
                        }
                    }
                }
                dp[i] = minC
                best[i] = ch
            }
        }

        var chosen: [Choice] = []
        var cur = 0
        if let ap = activePass, ap.remainingRides > 0, n > 0, raw[0].date <= ap.expiryDate {
            let t = PassTier(rides: ap.tierRides, price: ap.price)
            if let (_, obj) = evalWindow(startIdx: 0, cap: ap.remainingRides, marginal: 0, tier: t, isOwned: true, expDate: ap.expiryDate, reqFirst: false) {
                chosen.append(obj)
                cur = obj.nextIdx
            }
        }
        while cur < n {
            if let w = best[cur] { chosen.append(w); cur = w.nextIdx }
            else { cur += 1 }
        }

        var out = raw
        var passTotal = 0.0
        for w in chosen {
            passTotal += Double(w.tier.price)
            let sorted = w.used.sorted()
            for (idxStep, tIdx) in sorted.enumerated() {
                out[tIdx].usePass = true
                if idxStep == 0 && !w.isOwned { out[tIdx].buyPassTier = w.tier.rides }
            }
            for sk in w.skipped { out[sk].skipPassAlert = true }
        }

        var qrAcc: [String: Double] = [:]
        var qrSum = 0.0
        for t in out where !t.usePass {
            let ym = String(t.date.prefix(7))
            let cAcc = qrAcc[ym] ?? 0.0
            let c = cAcc >= 90.0 ? Double(t.fare) * 0.9 : Double(t.fare)
            qrAcc[ym] = cAcc + c
            qrSum += c
        }
        let combo = ((passTotal + qrSum) * 10).rounded() / 10
        let rec = !chosen.isEmpty && combo < pureNormal - 0.5
        return PlanSummary(
            workdayCount: Set(raw.map { $0.date }).count,
            totalTrips: n,
            pureNormalCost: pureNormal,
            optimalComboCost: rec ? combo : pureNormal,
            recommendPass: rec,
            skipCount: out.filter { $0.skipPassAlert }.count,
            trips: out
        )
    }
}
