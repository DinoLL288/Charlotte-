import XCTest

// Tests for the games logic (GamesLogic.swift). They run on Luke's Mac
// with `xcodebuild test -scheme CharlotteLuke` — there is no Xcode or
// Swift toolchain on the build VM, so nothing here has run yet.
final class GamesLogicTests: XCTestCase {

    // MARK: - Save the heart

    func testHangmanCorrectAndWrongGuesses() {
        var state = HangmanState(word: "HEART")
        let (afterH, resultH) = hangmanGuess(state, letter: "H")
        XCTAssertEqual(resultH, .correct)
        state = afterH
        let (afterZ, resultZ) = hangmanGuess(state, letter: "Z")
        XCTAssertEqual(resultZ, .wrong)
        XCTAssertEqual(afterZ.wrong, 1)
        XCTAssertEqual(hangmanLivesLeft(afterZ), 5)
    }

    func testHangmanAlreadyAndInvalid() {
        var state = HangmanState(word: "HEART")
        let (s1, _) = hangmanGuess(state, letter: "H")
        state = s1
        XCTAssertEqual(hangmanGuess(state, letter: "h").1, .already)
        XCTAssertEqual(hangmanGuess(state, letter: "1").1, .invalid)
        XCTAssertEqual(hangmanGuess(state, letter: "H").1, .already)
    }

    func testHangmanWinAndLoss() {
        var state = HangmanState(word: "CUPID")
        for ch in "CUPID" {
            let (next, _) = hangmanGuess(state, letter: ch)
            state = next
        }
        XCTAssertTrue(hangmanIsWon(state))
        XCTAssertTrue(hangmanIsOver(state))
        XCTAssertEqual(hangmanGuess(state, letter: "A").1, .over)

        var lost = HangmanState(word: "CUPID")
        for ch in "ABEFJK" {
            let (next, _) = hangmanGuess(lost, letter: ch)
            lost = next
        }
        XCTAssertTrue(hangmanIsLost(lost))
        XCTAssertEqual(hangmanLivesLeft(lost), 0)
        XCTAssertEqual(hangmanMaskedWord(lost), "_ _ _ _ _")
    }

    func testHangmanMaskedWord() {
        let state = HangmanState(word: "HEART", guessed: ["H", "A"], wrong: 0)
        XCTAssertEqual(hangmanMaskedWord(state), "H _ A _ _")
    }

    func testSaveTheHeartWordList() {
        XCTAssertEqual(saveTheHeartWords.count, 30)
        XCTAssertTrue(saveTheHeartWords.allSatisfy { $0.count == 5 })
        XCTAssertTrue(saveTheHeartWords.contains("HEART"))
        XCTAssertTrue(saveTheHeartWords.contains("HAPPY"))
    }

    // MARK: - Our Word

    func testOurWordPickIsDeterministic() {
        XCTAssertEqual(pickOurWordForDate("2026-12-04"), pickOurWordForDate("2026-12-04"))
        XCTAssertNotEqual(pickOurWordForDate("2026-12-04"), pickOurWordForDate("2026-12-05"))
        XCTAssertTrue(ourWordAnswers.contains(pickOurWordForDate("2026-12-04").lowercased()))
    }

    func testOurWordValidGuesses() {
        XCTAssertTrue(isValidOurWordGuess("heart"))
        XCTAssertTrue(isValidOurWordGuess("HEART"))
        XCTAssertFalse(isValidOurWordGuess("zzzzz"))
        XCTAssertFalse(isValidOurWordGuess("hear"))
        XCTAssertEqual(ourWordAnswers.count, 200)
    }

    func testEvaluateGuessRepeatedLettersCapped() {
        // Answer HEART has one E; a guess with three E's scores the one
        // in the right spot 'correct' and the others 'absent'.
        let marks = evaluateOurWordGuess("eerie", answer: "heart")
        XCTAssertEqual(marks[0], .absent) // E is in HEART, but the E is used up by the correct one
        XCTAssertEqual(marks[1], .correct) // E in the right spot
        XCTAssertEqual(marks[2], .present) // R is in HEART, wrong spot
        XCTAssertEqual(marks[3], .absent)
        XCTAssertEqual(marks[4], .absent) // third E: no E left
    }

    func testEvaluateGuessAllCorrect() {
        XCTAssertEqual(
            evaluateOurWordGuess("heart", answer: "heart"),
            [.correct, .correct, .correct, .correct, .correct])
    }

    func testOurWordShareGrid() {
        let grid = buildOurWordShareGrid(guesses: ["crane", "heart"], answer: "heart", dateKey: "2026-11-30")
        XCTAssertTrue(grid.hasPrefix("Our Word — 30 Nov 2026\n2/6"))
        XCTAssertTrue(grid.contains("🟩🟩🟩🟩🟩"))
        XCTAssertTrue(grid.hasSuffix("💙🩷 Charlotte & Luke"))
    }

    func testOurWordStreak() {
        let empty = OurWordStreak()
        let first = recordOurWordWin(empty, dateKey: "2026-12-04")
        XCTAssertEqual(first.current, 1)
        XCTAssertEqual(first.best, 1)
        // Same day again does not count twice.
        XCTAssertEqual(recordOurWordWin(first, dateKey: "2026-12-04").current, 1)
        // Next day continues the streak.
        let second = recordOurWordWin(first, dateKey: "2026-12-05")
        XCTAssertEqual(second.current, 2)
        // A gap restarts it.
        let restarted = recordOurWordWin(second, dateKey: "2026-12-07")
        XCTAssertEqual(restarted.current, 1)
        // A loss breaks it but keeps the best.
        let lost = recordOurWordLoss(second)
        XCTAssertEqual(lost.current, 0)
        XCTAssertEqual(lost.best, 2)
    }

    // MARK: - Four in a Row

    func testFourDropAndFullColumn() {
        var board = createFourBoard()
        XCTAssertEqual(fourDropDisc(&board, col: 0, playerName: "Luke"), 5)
        XCTAssertEqual(fourDropDisc(&board, col: 0, playerName: "Charlotte"), 4)
        for _ in 0..<4 { _ = fourDropDisc(&board, col: 0, playerName: "Luke") }
        XCTAssertEqual(fourLowestEmptyRow(board, col: 0), -1)
        XCTAssertEqual(fourDropDisc(&board, col: 0, playerName: "Luke"), -1)
        XCTAssertEqual(fourDropDisc(&board, col: 99, playerName: "Luke"), -1)
    }

    func testFourWinnerHorizontalVerticalDiagonal() {
        var horizontal = createFourBoard()
        for col in 0..<4 { _ = fourDropDisc(&horizontal, col: col, playerName: "Luke") }
        // Luke's discs land on the bottom row, columns 0–3.
        XCTAssertEqual(fourFindWinner(horizontal)?.player, "Luke")
        XCTAssertEqual(fourFindWinner(horizontal)?.cells.count, 4)

        var vertical = createFourBoard()
        for _ in 0..<4 { _ = fourDropDisc(&vertical, col: 3, playerName: "Charlotte") }
        XCTAssertEqual(fourFindWinner(vertical)?.player, "Charlotte")

        var diagonal = createFourBoard()
        diagonal[5][0] = "Luke"
        diagonal[4][1] = "Luke"
        diagonal[3][2] = "Luke"
        diagonal[2][3] = "Luke"
        XCTAssertEqual(fourFindWinner(diagonal)?.player, "Luke")

        XCTAssertNil(fourFindWinner(createFourBoard()))
    }

    func testFourBoardFull() {
        var board = createFourBoard()
        XCTAssertFalse(fourIsBoardFull(board))
        for row in 0..<fourRows {
            for col in 0..<fourCols {
                board[row][col] = (row + col) % 2 == 0 ? "Luke" : "Charlotte"
            }
        }
        XCTAssertTrue(fourIsBoardFull(board))
    }

    func testHexHelpers() {
        XCTAssertTrue(isValidHex("#2a78a8"))
        XCTAssertFalse(isValidHex("2a78a8"))
        XCTAssertFalse(isValidHex("#2a78a"))
        XCTAssertFalse(isValidHex("#2a78ag"))
        XCTAssertEqual(lightenHex("#000000", amount: 1), "#ffffff")
        XCTAssertEqual(lightenHex("#000000", amount: 0), "#000000")
        XCTAssertNil(lightenHex("nope", amount: 0.5))
    }

    func testFourFallDurationClamps() {
        XCTAssertEqual(fourFallDurationMs(10), 220)
        XCTAssertEqual(fourFallDurationMs(10000), 700)
        XCTAssertEqual(fourFallDurationMs(200), 280)
    }

    // MARK: - Bubble Pop + Color Tap

    func testBubblePopGain() {
        XCTAssertEqual(bubblePopGain(combo: 0, frenzySecondsLeft: 0), 1)
        XCTAssertEqual(bubblePopGain(combo: 5, frenzySecondsLeft: 0), 2)
        XCTAssertEqual(bubblePopGain(combo: 5, frenzySecondsLeft: 10), 4)
        XCTAssertEqual(bubblePopGain(combo: 10, frenzySecondsLeft: 0), 3)
    }

    func testBubblePopToneRisesWithCombo() {
        XCTAssertEqual(bubblePopToneHz(combo: 0), 400)
        XCTAssertEqual(bubblePopToneHz(combo: 5), 550)
        XCTAssertGreaterThan(bubblePopToneHz(combo: 10), bubblePopToneHz(combo: 0))
    }

    func testColorTapRounds() {
        for _ in 0..<20 {
            let round = nextColorTapRound()
            XCTAssertTrue(colorTapColors.contains { $0.name == round.word.name })
            XCTAssertTrue(colorTapColors.contains { $0.name == round.ink.name })
        }
        XCTAssertEqual(colorTapColors.count, 4)
    }

    // MARK: - Ball course

    func testBallCourseStickerLookup() {
        XCTAssertEqual(ballCourseStickers.count, 12)
        XCTAssertEqual(ballCourseStickerById("heart")?.icon, "🩷")
        XCTAssertNil(ballCourseStickerById("nope"))
    }

    func testBallCourseCollideCircleBounces() {
        var ball = CourseBall(x: 100, y: 100, vx: 0, vy: 5, r: 10, hue: 0)
        ballCourseCollideCircle(&ball, cx: 100, cy: 125, cr: 26, bounce: 0.8)
        XCTAssertLessThan(ball.vy, 0) // bounced back up
        XCTAssertEqual(ball.y, 125 - 36, accuracy: 0.001)
    }

    func testBallCourseStepFallsAndRests() {
        var ball = CourseBall(x: 100, y: 100, vx: 0, vy: 0, r: 10, hue: 0)
        for _ in 0..<600 {
            ballCourseStep(&ball, dtMs: 16.7, width: 300, height: 400, stickers: [])
        }
        XCTAssertEqual(ball.y, 400 - 10, accuracy: 1)
        XCTAssertTrue(ball.restMs > 0)
        // Sitting still for 4 seconds counts as resting.
        XCTAssertTrue(ballCourseIsResting(CourseBall(x: 0, y: 0, vx: 0, vy: 0, r: 10, hue: 0, restMs: 4000)))
    }

    func testBallCourseCollideBallsSeparates() {
        var a = CourseBall(x: 100, y: 100, vx: 0, vy: 0, r: 10, hue: 0)
        var b = CourseBall(x: 115, y: 100, vx: 0, vy: 0, r: 10, hue: 0)
        ballCourseCollideBalls(&a, &b)
        let dx = b.x - a.x
        XCTAssertGreaterThanOrEqual(dx, 20)
    }

    // MARK: - Date spinner

    func testSpinnerSegmentMath() {
        XCTAssertEqual(spinnerSegmentSize(4), 90)
        XCTAssertEqual(spinnerSegmentForRotation(0, count: 4), 0)
        XCTAssertEqual(spinnerSegmentForRotation(-90, count: 4), 1)
        XCTAssertEqual(spinnerSegmentForRotation(360, count: 4), 0)
    }

    func testSpinnerTargetRotationLands() {
        let target = spinnerTargetRotation(currentRotation: 0, index: 2, count: 4, extraTurns: 5)
        XCTAssertEqual(spinnerSegmentForRotation(target, count: 4), 2)
        XCTAssertGreaterThan(target, 5 * 360)
    }

    func testSplitSpinnerLabel() {
        XCTAssertEqual(splitSpinnerLabel("Movie night"), ["Movie", "night"])
        XCTAssertEqual(splitSpinnerLabel("Picnic"), ["Picnic"])
        XCTAssertEqual(splitSpinnerLabel(""), [""])
    }

    func testFilterIdeasAndDuplicates() {
        XCTAssertEqual(filterDateIdeas(defaultDateIdeas, category: "home").count, 4)
        XCTAssertEqual(filterDateIdeas(defaultDateIdeas, category: "all").count, 10)
        XCTAssertTrue(isDuplicateDateIdea(defaultDateIdeas, label: "movie night"))
        XCTAssertFalse(isDuplicateDateIdea(defaultDateIdeas, label: "New idea"))
        XCTAssertTrue(isDuplicateDateIdea(defaultDateIdeas, label: "  "))
    }

    // MARK: - Would you rather

    func testWyrPickIsDeterministic() {
        XCTAssertEqual(pickWouldYouRatherForDate("2026-12-04").a,
                       pickWouldYouRatherForDate("2026-12-04").a)
        XCTAssertEqual(wouldYouRatherQuestions.count, 365)
    }

    func testWyrMatchAndStreak() {
        let state: WyrState = [
            "2026-12-04": ["Luke": "a", "Charlotte": "a"],
            "2026-12-03": ["Luke": "b", "Charlotte": "b"],
            "2026-12-02": ["Luke": "a", "Charlotte": "b"],
        ]
        XCTAssertTrue(wyrIsMatch(state["2026-12-04"]))
        XCTAssertFalse(wyrIsMatch(state["2026-12-02"]))
        XCTAssertEqual(wyrTotalMatches(state), 2)
        XCTAssertEqual(wyrMatchStreak(state, todayKey: "2026-12-04"), 2)
        // Today unanswered does not break the streak.
        let pending: WyrState = ["2026-12-03": ["Luke": "b", "Charlotte": "b"]]
        XCTAssertEqual(wyrMatchStreak(pending, todayKey: "2026-12-04"), 1)
    }

    func testWyrNormalizeDropsJunk() {
        let raw: [String: [String: String]] = [
            "2026-12-04": ["Luke": "a", "Charlotte": "z", "Mallory": "a"],
            "not-a-date": ["Luke": "a"],
            "2020-01-01": ["Luke": "a"],
        ]
        let out = normalizeWyrState(raw, today: "2026-12-04")
        XCTAssertEqual(out["2026-12-04"], ["Luke": "a"])
        XCTAssertNil(out["not-a-date"])
        XCTAssertNil(out["2020-01-01"])
        XCTAssertEqual(wyrHistoryEntries(out, todayKey: "2026-12-04").count, 0)
    }

    func testWyrDateKeyRoundTrip() {
        XCTAssertEqual(wyrDateKeyForDayNumber(ourWordDayNumber("2026-12-04")), "2026-12-04")
        XCTAssertEqual(wyrDateKeyForDayNumber(ourWordDayNumber("2026-01-01")), "2026-01-01")
    }

    // MARK: - Fidget balls

    func testFidgetBallFalls() {
        var ball = FidgetBall(x: 100, y: 0, vx: 0, vy: 0, r: 6, hue: 0)
        for _ in 0..<120 {
            fidgetStep(&ball, dt: 1 / 60, width: 300, floorY: 500)
        }
        XCTAssertGreaterThan(ball.y, 100)
        XCTAssertLessThanOrEqual(ball.y, 500 - 6)
    }

    func testFidgetBallSettlesOnFloor() {
        var ball = FidgetBall(x: 100, y: 490, vx: 0, vy: 0.1, r: 6, hue: 0)
        for _ in 0..<600 {
            fidgetStep(&ball, dt: 1 / 60, width: 300, floorY: 500)
            if ball.settled { break }
        }
        XCTAssertTrue(ball.settled)
    }

    func testFidgetHeapPositions() {
        let first = fidgetHeapPosition(index: 0, ballRadius: 6, width: 360, floorY: 600)
        XCTAssertEqual(first.y, 600 - 6, accuracy: 0.001)
        XCTAssertGreaterThan(first.x, 0)
        XCTAssertLessThan(first.x, 360)
        // Row 2 sits one row above row 1.
        let row2 = fidgetHeapPosition(index: 48, ballRadius: 6, width: 360, floorY: 600)
        XCTAssertLessThan(row2.y, first.y)
        // 160 balls stay inside the width.
        for i in 0..<160 {
            let p = fidgetHeapPosition(index: i, ballRadius: 6, width: 360, floorY: 600)
            XCTAssertGreaterThanOrEqual(p.x, 0)
            XCTAssertLessThanOrEqual(p.x, 360)
        }
    }
}
