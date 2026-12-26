import XCTest

/// Walks through the app the way a person would, with made-up prices, and takes the pictures to look at.
final class TourTests: XCTestCase {
    private let app = XCUIApplication()

    private func launch(_ language: String, _ region: String) {
        // The logic tests run inside the app, which then has already asked GitHub for the version of the day.
        app.launchArguments = ["-AppleLanguages", "(\(language))", "-AppleLocale", region, "-versionAt", "0"]
        app.launchEnvironment["STOCKS_SAMPLE"] = "1"
        app.launch()
    }

    private func shot(_ name: String) {
        let picture = XCTAttachment(screenshot: app.screenshot())
        picture.name = name
        picture.lifetime = .keepAlways
        add(picture)
    }

    private func tap(_ label: String, line: UInt = #line) {
        let button = app.buttons[label].firstMatch
        XCTAssertTrue(button.waitForExistence(timeout: 8), "\(label) is missing", line: line)
        // On a slow computer the sheet before it can still be on its way out, and the tap would miss.
        let end = Date.now.addingTimeInterval(8)
        while !button.isHittable && Date.now < end { usleep(200_000) }
        button.tap()
    }

    private func row(_ text: String) -> XCUIElement { app.buttons.matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch }

    private func type(_ text: String, into label: String) {
        let field = app.textFields[label]
        XCTAssertTrue(field.waitForExistence(timeout: 5), label)
        field.tap()
        field.typeText(text)
    }

    func testTour() {
        continueAfterFailure = false
        launch("sl", "sl_SI")
        XCTAssertTrue(app.buttons["Razumem"].waitForExistence(timeout: 20))
        shot("01-omejitev")
        tap("Razumem")

        for name in ["Bitcoin", "Ethereum", "Apple Inc.", "SAP SE"] {
            tap("Dodaj")
            XCTAssertTrue(row(name).waitForExistence(timeout: 8))
            if name == "Ethereum" { shot("02-iskanje") }
            row(name).tap()
            XCTAssertTrue(app.staticTexts["Spremljam"].waitForExistence(timeout: 8))
            sleep(1)
        }
        XCTAssertTrue(app.staticTexts["Na voljo je različica 9.9"].exists)
        shot("03-seznam")

        tap("Moja denarnica")
        for (name, qty, cost) in [("Bitcoin", "0,5", "40000"), ("Apple Inc.", "2", "400")] {
            tap("Dodaj")
            XCTAssertTrue(row(name).waitForExistence(timeout: 8))
            row(name).tap()
            type(qty, into: "Količina v lasti")
            type(cost, into: "Povprečna nabavna cena (neobvezno)")
            if name == "Bitcoin" { shot("04-kolicina") }
            tap("Shrani")
            sleep(1)
        }
        shot("05-denarnica")
        tap("Skrij zneske")
        XCTAssertTrue(app.buttons["Pokaži zneske"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["•••"].exists)
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "≈")).firstMatch.exists)
        shot("05a-skrito")

        row("BTC").tap()
        XCTAssertTrue(app.buttons["Svečni graf"].waitForExistence(timeout: 8))
        sleep(2)
        XCTAssertTrue(app.staticTexts["Cene: Binance"].exists)
        shot("06-podrobnosti")
        let chart = app.otherElements.matching(NSPredicate(format: "label BEGINSWITH %@", "Graf cene")).firstMatch
        if chart.exists { chart.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.5)).tap() }
        shot("07-odcitek")
        tap("Svečni graf")
        tap("4 h")
        sleep(2)
        shot("08a-4-ure")
        for (range, name) in [("3M", "08b-3m"), ("YTD", "08c-ytd"), ("5L", "08d-5-let"), ("Vse", "08e-vse")] {
            tap(range)
            sleep(2)
            XCTAssertFalse(app.staticTexts["Grafa ni bilo mogoče naložiti."].exists)
            shot(name)
        }
        XCTAssertTrue(app.staticTexts["Cene: Binance, Yahoo Finance"].exists)
        tap("1M")
        sleep(2)
        shot("08-svece")

        app.swipeUp()
        tap("Dodaj alarm")
        tap("Dnevni premik")
        tap("5 %")
        shot("09-alarm")
        tap("Shrani")
        let system = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let allow = system.alerts.buttons.element(boundBy: 1)
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        XCTAssertTrue(app.staticTexts["Dnevni premik ±5 % ali več"].waitForExistence(timeout: 5))
        shot("10-alarm-shranjen")

        app.navigationBars.buttons.element(boundBy: 0).tap()
        tap("Nastavitve")
        shot("11-nastavitve")
        tap("Temna")
        sleep(1)
        shot("12-temna")
        app.swipeUp()
        shot("12a-viri")
        app.swipeUp()
        let drawer = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Omejitev odgovornosti")).firstMatch
        XCTAssertTrue(drawer.waitForExistence(timeout: 8))
        drawer.tap()
        sleep(1)
        shot("13-omejitev-odprta")

        // Everything has to be there after a restart, also in another language.
        app.terminate()
        launch("de", "de_DE")
        XCTAssertTrue(app.staticTexts["Merkliste"].waitForExistence(timeout: 20))
        XCTAssertTrue(row("SAP").waitForExistence(timeout: 5))
        sleep(2)
        shot("14-nemscina")
        tap("Mein Wallet")
        XCTAssertTrue(row("BTC").waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["Beträge anzeigen"].exists, "The amounts have to stay hidden")
        shot("15-nemscina-denarnica")
        tap("Beträge anzeigen")
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "≈")).firstMatch.waitForExistence(timeout: 5))
        tap("Wallet teilen")
        sleep(4)
        shot("16-deljenje")
    }
}
