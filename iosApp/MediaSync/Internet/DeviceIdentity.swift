// Copyright 2026 The MediaSync Authors
// SPDX-License-Identifier: Apache-2.0

import Foundation
import Security

/// This phone's identity, as the Kotlin side made and keeps it (transport/lan-apple AppleIdentityProvider): the P-256
/// private key in ANSI X9.63 form and the DER certificate, as two generic-password Keychain items under the same service
/// and accounts. Swift only reads them, so the device id that paired phones know is the same one; no key is made here.
struct DeviceIdentity {
    /// The DER certificate: its SHA-256 is the device id.
    let certificate: Data
    /// The identity's private key, to sign requests with.
    let privateKey: SecKey

    /// This phone's device id: the SHA-256 of [certificate].
    var deviceId: Data {
        deviceIdOf(certificate: certificate)
    }

    enum Failure: Error, Equatable {
        /// No identity is saved yet: the app makes one at launch, so this means the launch did not finish.
        case notSaved
        /// Only one of the two items is there.
        case partial
        case keychain(OSStatus)
        case badKey(String)
    }

    /// The Keychain service of the identity items (KeychainIdentityStore.kt).
    static let service = "io.github.danyk20.mediasync.lan-identity"
    static let keyAccount = "identity-key"
    static let certificateAccount = "identity-certificate"

    /// Reads the saved identity from the Keychain.
    static func load() throws -> DeviceIdentity {
        let key = try read(keyAccount)
        let certificate = try read(certificateAccount)
        switch (key, certificate) {
        case (nil, nil):
            throw Failure.notSaved
        case let (key?, certificate?):
            return DeviceIdentity(certificate: certificate, privateKey: try privateKey(x963: key))
        default:
            throw Failure.partial
        }
    }

    /// Signs [message] with the identity key (ECDSA over its SHA-256); the result is DER, which the Worker expects.
    func sign(_ message: Data) throws -> Data {
        var error: Unmanaged<CFError>?
        guard let signature = SecKeyCreateSignature(
            privateKey,
            .ecdsaSignatureMessageX962SHA256,
            message as CFData,
            &error
        ) else {
            let reason = error?.takeRetainedValue().localizedDescription ?? "unknown"
            throw Failure.badKey("SecKeyCreateSignature failed: \(reason)")
        }
        return signature as Data
    }

    private static func read(_ account: String) throws -> Data? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        switch status {
        case errSecSuccess:
            return result as? Data
        case errSecItemNotFound:
            return nil
        default:
            throw Failure.keychain(status)
        }
    }

    private static func privateKey(x963: Data) throws -> SecKey {
        var error: Unmanaged<CFError>?
        let attributes: [String: Any] = [
            kSecAttrKeyType as String: kSecAttrKeyTypeECSECPrimeRandom,
            kSecAttrKeyClass as String: kSecAttrKeyClassPrivate,
        ]
        guard let key = SecKeyCreateWithData(x963 as CFData, attributes as CFDictionary, &error) else {
            let reason = error?.takeRetainedValue().localizedDescription ?? "unknown"
            throw Failure.badKey("SecKeyCreateWithData rejected the saved key: \(reason)")
        }
        return key
    }
}
