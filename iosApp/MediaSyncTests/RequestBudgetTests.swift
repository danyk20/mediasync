// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import XCTest

/// The timeout of one Worker request, from the time left until the caller's deadline. Pure: no network.
final class RequestBudgetTests: XCTestCase {
    func testLongTimeLeftIsCappedAt20Seconds() {
        XCTAssertEqual(RequestBudget.timeout(timeLeft: 30), 20)
        XCTAssertEqual(RequestBudget.timeout(timeLeft: 20), 20)
    }

    func testShortTimeLeftIsUsedAsIs() {
        XCTAssertEqual(RequestBudget.timeout(timeLeft: 7.5), 7.5)
    }

    func testTimeLeftBelowOneSecondIsRaisedToTheFloor() {
        XCTAssertEqual(RequestBudget.timeout(timeLeft: 0.2), 1)
        XCTAssertEqual(RequestBudget.timeout(timeLeft: 1), 1)
    }

    func testNoTimeLeftGivesNoRequest() {
        XCTAssertNil(RequestBudget.timeout(timeLeft: 0))
        XCTAssertNil(RequestBudget.timeout(timeLeft: -3))
    }
}
