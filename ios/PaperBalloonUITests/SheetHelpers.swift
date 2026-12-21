import XCTest

extension XCUIApplication {
    func enterPartialRoomCode(_ code: String) -> XCUIElement {
        let enter = buttons["Enter code manually"].firstMatch
        XCTAssertTrue(enter.waitForExistence(timeout: 10))
        enter.tap()
        let title = staticTexts["Enter room code"]
        XCTAssertTrue(title.waitForExistence(timeout: 5))
        XCTAssertTrue(keyboards.firstMatch.waitForExistence(timeout: 5))
        typeText(code)
        waitForKeyboard(below: title)
        return title
    }

    func editNameWithoutSaving() -> XCUIElement {
        let title = staticTexts["Name"]
        let field = textFields["Name"]
        XCTAssertTrue(title.waitForExistence(timeout: 5))
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        XCTAssertTrue(keyboards.firstMatch.waitForExistence(timeout: 5))
        let original = field.value as? String ?? ""
        field.typeText("x")
        let edited = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value != %@", original), object: field)
        XCTAssertEqual(XCTWaiter.wait(for: [edited], timeout: 30), .completed)
        waitForKeyboard(below: title)
        return title
    }

    private func waitForKeyboard(below title: XCUIElement) {
        // On a real phone typeText can briefly park the keyboard below the
        // screen. Wait until it has lifted the sheet before aiming the drag.
        let keyboard = keyboards.firstMatch
        let visible = NSPredicate { _, _ in
            guard keyboard.exists else { return false }
            let keys = keyboard.frame
            return self.frame.contains(keys) && title.frame.maxY < keys.minY
        }
        let ready = XCTNSPredicateExpectation(predicate: visible, object: nil)
        // One look at the frames can take over 4 s on a CI simulator that has just booted.
        XCTAssertEqual(XCTWaiter.wait(for: [ready], timeout: 30), .completed)
    }

    func dismissWithOneDrag(from title: XCUIElement) {
        // A single pull within the sheet, ending above the keyboard even on an SE.
        let start = title.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        start.press(forDuration: 0.05, thenDragTo: start.withOffset(CGVector(dx: 0, dy: 140)))
        XCTAssertTrue(title.waitForNonExistence(timeout: 5))
        XCTAssertTrue(keyboards.firstMatch.waitForNonExistence(timeout: 5))
    }
}
