import Foundation
#if os(iOS)
import UIKit
#elseif os(macOS)
import AppKit
#endif

// Gallery photo upload — the website's gallery.js upload flow, the
// way the Android app does it (UploadCard): raw upload to Google
// Photos with the server-minted token, create the media item, then
// register it in our gallery index. The token comes from
// /api/google-auth and carries photoslibrary.appendonly, so no Google
// sign-in popup is needed on the phone.
//
// The site only accepts jpeg/png/webp/gif/avif, so a picked photo is
// re-encoded as JPEG on-device first (iPhone photos arrive as HEIC,
// which the site rejects). Max 200 MB, like the Android app.

let galleryUploadTypes: Set<String> = ["image/jpeg", "image/png", "image/webp", "image/gif", "image/avif"]
let galleryUploadMaxBytes = 200 * 1024 * 1024

/// A photo picked on-device, re-encoded as JPEG and ready to upload.
struct PickedPhoto {
    let data: Data
    let fileName: String
    let contentType: String
}

/// Sanitize a file name the way the website does: NFKD, anything but
/// letters/digits/._- becomes _, at most 200 characters.
func sanitizedUploadFileName(_ name: String) -> String {
    let folded = name.folding(options: .diacriticInsensitive, locale: .current)
    let cleaned = folded.unicodeScalars.map { scalar in
        let c = Character(scalar)
        return c.isLetter || c.isNumber || c == "." || c == "_" || c == "-" ? String(c) : "_"
    }.joined()
    let trimmed = String(cleaned.prefix(200))
    return trimmed.isEmpty ? "memory.jpg" : trimmed
}

/// Re-encode image bytes as JPEG, for upload. Returns nil when the
/// bytes are not a readable image.
func jpegDataForUpload(from imageData: Data) -> Data? {
#if os(iOS)
    guard let image = UIImage(data: imageData) else { return nil }
    return image.jpegData(compressionQuality: 0.85)
#elseif os(macOS)
    guard let image = NSImage(data: imageData),
          let tiff = image.tiffRepresentation,
          let rep = NSBitmapImageRep(data: tiff) else { return nil }
    return rep.representation(using: .jpeg, properties: [.compressionFactor: 0.85])
#else
    return nil
#endif
}

/// A photo picked on this device, ready to upload: re-encoded as JPEG
/// with a safe file name. `originalName` is the file's own name when
/// the picker knows it; otherwise a dated name is generated.
func preparePhotoForUpload(imageData: Data, originalName: String?) -> PickedPhoto? {
    guard let jpeg = jpegDataForUpload(from: imageData), !jpeg.isEmpty else { return nil }
    let base = (originalName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    let name: String
    if base.isEmpty {
        let formatter = DateFormatter()
        formatter.dateFormat = "yyyyMMdd-HHmmss"
        name = "IMG-\(formatter.string(from: Date())).jpg"
    } else {
        let stem = (base as NSString).deletingPathExtension
        name = sanitizedUploadFileName(stem.isEmpty ? "memory" : stem) + ".jpg"
    }
    return PickedPhoto(data: jpeg, fileName: name, contentType: "image/jpeg")
}

// MARK: - Google Photos upload (with progress)

/// Uploads bytes to Google Photos with progress reporting, using a
/// URLSession delegate: `URLSession.upload(for:from:)` reports no
/// progress, and the gallery shows a real progress bar like the site.
private final class GooglePhotosUploadSession: NSObject, URLSessionDataDelegate {
    private var received = Data()
    private var continuation: CheckedContinuation<String, Error>?
    private let onProgress: (Double) -> Void

    init(onProgress: @escaping (Double) -> Void) {
        self.onProgress = onProgress
    }

    /// POST raw bytes to /v1/uploads; resolves with the upload token
    /// Google returns as the plain response body.
    func uploadToken(accessToken: String, data: Data, contentType: String, fileName: String) async throws -> String {
        let config = URLSessionConfiguration.default
        config.httpCookieStorage = nil
        let session = URLSession(configuration: config, delegate: self, delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        var request = URLRequest(url: URL(string: "https://photoslibrary.googleapis.com/v1/uploads")!)
        request.httpMethod = "POST"
        request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        request.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        request.setValue(contentType, forHTTPHeaderField: "X-Goog-Upload-Content-Type")
        request.setValue("raw", forHTTPHeaderField: "X-Goog-Upload-Protocol")
        request.setValue(fileName, forHTTPHeaderField: "X-Goog-Upload-File-Name")
        let task = session.uploadTask(with: request, from: data)
        let token: String = try await withCheckedThrowingContinuation { continuation in
            self.continuation = continuation
            task.resume()
        }
        return token
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didSendBodyData bytesSent: Int64, totalBytesSent: Int64, totalBytesExpectedToSend: Int64) {
        guard totalBytesExpectedToSend > 0 else { return }
        let fraction = Double(totalBytesSent) / Double(totalBytesExpectedToSend)
        Task { @MainActor in self.onProgress(fraction) }
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        received.append(data)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let continuation else { return }
        self.continuation = nil
        if let error {
            continuation.resume(throwing: error)
            return
        }
        if let http = task.response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            if http.statusCode == 401 {
                continuation.resume(throwing: ApiError.server("Our Google Photos connection expired. Connect our shared Google Photos again, then save the photo."))
            } else {
                continuation.resume(throwing: ApiError.server("Google Photos rejected our upload (HTTP \(http.statusCode))."))
            }
            return
        }
        let token = String(data: received, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if token.isEmpty {
            continuation.resume(throwing: ApiError.server("Google Photos did not return an upload token."))
        } else {
            continuation.resume(returning: token)
        }
    }
}

/// Create the media item in Google Photos from an upload token.
/// Returns the new media item id.
private func googleBatchCreateMediaItem(accessToken: String, uploadToken: String, fileName: String) async throws -> String {
    var request = URLRequest(url: URL(string: "https://photoslibrary.googleapis.com/v1/mediaItems:batchCreate")!)
    request.httpMethod = "POST"
    request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
    request.setValue("application/json", forHTTPHeaderField: "Content-Type")
    request.httpBody = try JSONSerialization.data(withJSONObject: [
        "newMediaItems": [[
            "simpleMediaItem": ["uploadToken": uploadToken, "fileName": fileName],
        ]],
    ])
    let (data, response) = try await URLSession.shared.data(for: request)
    guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
        throw ApiError.server("Google Photos received the upload but could not add it to our library.")
    }
    guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
          let results = json["newMediaItemResults"] as? [[String: Any]],
          let first = results.first,
          let mediaItem = first["mediaItem"] as? [String: Any],
          let id = mediaItem["id"] as? String, !id.isEmpty else {
        let message = ((try? JSONSerialization.jsonObject(with: data) as? [String: Any])
            .flatMap { $0["newMediaItemResults"] as? [[String: Any]] }?.first
            .flatMap { $0["status"] as? [String: Any] }
            .flatMap { $0["message"] as? String })
        throw ApiError.server(message ?? "Google Photos received the upload but could not add it to our library.")
    }
    return id
}

/// Upload a photo the way the website does: raw upload to Google
/// Photos with the server-minted token, create the media item, then
/// register it in our gallery index. `onProgress` gets 0–1 as the
/// bytes go up. Throws a human-readable ApiError when any step fails.
func uploadPhotoToGooglePhotos(
    _ photo: PickedPhoto,
    albums: [String],
    onProgress: @escaping (Double) -> Void = { _ in }
) async throws {
    guard photo.data.count <= galleryUploadMaxBytes else {
        throw ApiError.server("That photo is too large to upload.")
    }
    guard !albums.isEmpty else {
        throw ApiError.server("Choose an album first (or make one).")
    }
    let token = try await ApiClient.shared.googleToken()
    let session = GooglePhotosUploadSession(onProgress: onProgress)
    let uploadToken = try await session.uploadToken(
        accessToken: token.accessToken, data: photo.data,
        contentType: photo.contentType, fileName: photo.fileName
    )
    let mediaItemId = try await googleBatchCreateMediaItem(
        accessToken: token.accessToken, uploadToken: uploadToken, fileName: photo.fileName
    )
    try await ApiClient.shared.registerGooglePhoto(
        mediaItemId: mediaItemId, name: photo.fileName,
        contentType: photo.contentType, size: photo.data.count, albums: albums
    )
}
