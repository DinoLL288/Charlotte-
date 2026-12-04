import Foundation

// Games API — playful tokens and Would you rather, on top of ApiClient.
//   GET  /api/question-room?view=playful-state  -> {tokens: {Luke: n, Charlotte: n}}
//   POST /api/question-room {action: "playful-award", user, amount} (1–50)
//        -> {state: {tokens: {...}}} — adds tokens, like the site's games.
//   POST /api/question-room {action: "playful-spend", user, amount}
//        -> {ok, state} — the worker rejects it when the balance is short.
//   GET  /api/would-you-rather  -> {days: {dateKey: {Luke: "a"|"b", ...}}, sha}
//   POST /api/would-you-rather {action: "pick", user, choice} -> same state.

struct PlayfulStateResponse: Decodable {
    var tokens: [String: Int] = [:]
    // The worker stores finds as objects {user, emoji, rare, at}
    // (question-room-worker 'playful-find'); the whole playful-state
    // call — including the token balance — broke when this was modelled
    // as [String], so finds are objects, like discoveries.html reads.
    var finds: [PlayfulFind] = []
}

struct WouldYouRatherResponse: Decodable {
    var days: [String: [String: String]] = [:]
    var sha: String? = nil
    var ok: Bool = false
    var error: String? = nil
}

extension ApiClient {

    // MARK: - Playful tokens (question-room-worker playful-award)

    /// Both token balances. The whole call — including the token
    /// balance — is the playful state, so a failure here just means
    /// the balance shows as 0 until it loads.
    func playfulTokens(user: String) async throws -> Int {
        let state: PlayfulStateResponse = try await get("api/question-room?view=playful-state")
        return state.tokens[user] ?? 0
    }

    /// Award tokens to `user` (1–50 per call, like the site, which
    /// caps each flush at 50). Returns the new balance.
    func awardTokens(user: String, amount: Int) async throws -> Int {
        let json = try await postJSON("api/question-room", body: [
            "action": "playful-award", "user": user, "amount": min(max(amount, 1), 50),
        ])
        guard let tokens = (json["state"] as? [String: Any])?["tokens"] as? [String: Any],
              let balance = tokens[user] as? Int else {
            throw ApiError.server((json["error"] as? String) ?? "Could not award tokens.")
        }
        return balance
    }

    /// Spend tokens (Bubble Pop power-ups). The worker rejects it when
    /// the balance is short. Returns the new balance.
    func spendTokens(user: String, amount: Int) async throws -> Int {
        let json = try await postJSON("api/question-room", body: [
            "action": "playful-spend", "user": user, "amount": amount,
        ])
        guard json["ok"] as? Bool == true,
              let tokens = (json["state"] as? [String: Any])?["tokens"] as? [String: Any],
              let balance = tokens[user] as? Int else {
            throw ApiError.server((json["error"] as? String) ?? "Could not spend tokens.")
        }
        return balance
    }

    // MARK: - Would you rather (functions/api/would-you-rather.js)

    /// GET /api/would-you-rather — the shared picks for every stored day.
    func wouldYouRather() async throws -> WouldYouRatherResponse {
        let response: WouldYouRatherResponse = try await get("api/would-you-rather")
        if let error = response.error, !error.isEmpty {
            throw ApiError.server(error)
        }
        return response
    }

    /// POST {action: "pick", user, choice} — one pick per person per day.
    func pickWouldYouRather(user: String, choice: String) async throws -> WouldYouRatherResponse {
        let response: WouldYouRatherResponse = try await post(
            "api/would-you-rather", body: ["action": "pick", "user": user, "choice": choice]
        ).value
        if let error = response.error, !error.isEmpty {
            throw ApiError.server(error)
        }
        return response
    }
}
