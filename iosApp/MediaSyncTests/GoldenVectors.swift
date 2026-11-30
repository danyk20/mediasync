// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation
import XCTest

/// The golden vectors of the Worker protocol, shared with the Kotlin tests: transport/rendezvous/src/test/resources/golden,
/// added to this test bundle as the folder `golden` (iosApp/project.yml), so there is one copy of them.
enum GoldenVectors {
    /// The vector file `name` (without `.json`) as a dictionary.
    static func load(_ name: String) throws -> [String: Any] {
        let url = try XCTUnwrap(
            Bundle(for: GoldenBundleMarker.self).url(forResource: name, withExtension: "json", subdirectory: "golden"),
            "The golden vector \(name).json is not in the test bundle"
        )
        let object = try JSONSerialization.jsonObject(with: Data(contentsOf: url))
        return try XCTUnwrap(object as? [String: Any], "\(name).json is not a JSON object")
    }

    static func string(_ vector: [String: Any], _ key: String) throws -> String {
        try XCTUnwrap(vector[key] as? String, "The vector has no \(key)")
    }

    /// Bytes from a hex string.
    static func hex(_ text: String) throws -> Data {
        var bytes = Data()
        var index = text.startIndex
        while index < text.endIndex {
            let next = text.index(index, offsetBy: 2)
            bytes.append(try XCTUnwrap(UInt8(text[index..<next], radix: 16), "Not hex: \(text)"))
            index = next
        }
        return bytes
    }

    /// Bytes from a base64url string without padding.
    static func base64Url(_ text: String) throws -> Data {
        var standard = text.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while standard.count % 4 != 0 {
            standard += "="
        }
        return try XCTUnwrap(Data(base64Encoded: standard), "Not base64url: \(text)")
    }
}

/// A class in the test bundle, so the bundle can be found.
private final class GoldenBundleMarker {}
