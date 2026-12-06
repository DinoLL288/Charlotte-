import Foundation

// YouTube video upload — assets/js/gallery-videos.js, done natively the
// way the Android app does it (Repository.uploadVideoToYoutube): pick a
// video from this device, give it a title, and the app uploads it to our
// shared YouTube channel as Unlisted with a resumable upload, then adds
// it to our video shelf. No WebView, no browser, no Google sign-in popup
// on the phone — the token comes from the server's stored connection,
// the same way photo uploads already work.
//
// That only works once the youtube-upload-scope site change is merged
// and the shared Google account is connected again on the website, so
// the stored connection carries the YouTube upload scope. Until then
// the upload screen says so plainly instead of failing halfway through.
// (The site change is merged — PR #2, merge 3c5371b — and the shared
// account was re-connected 2026-12-04 with youtube.upload +
// youtube.readonly granted. The app still checks the site's
// youtubeUpload status flag first and never pretends to upload when
// it is false.)

/// The scopes a minted token must carry before Google will accept a
/// YouTube upload. The shared server connection asks for these since
/// the youtube-upload-scope site change; older Photos-only tokens
/// fail this check and the upload screen says so plainly.
let youtubeUploadScope = "https://www.googleapis.com/auth/youtube.upload"
let youtubeReadonlyScope = "https://www.googleapis.com/auth/youtube.readonly"

/// Our shared YouTube channel. The site checks the channel handle
/// before uploading (gallery-videos.js) and warns when it is not
/// this one, so a video never lands on a personal channel by mistake.
let expectedYoutubeChannelHandle = "secretdino.ll27"

/// The site uploads in 16 MB chunks (gallery-videos.js).
let youtubeUploadChunkBytes: Int64 = 16 * 1024 * 1024

/// How many times a broken chunk is retried before the upload gives
/// up, mirroring the site.
let youtubeUploadMaxRecoveries = 3

/// Our shared YouTube channel, from the channels list for this token.
struct YoutubeChannel: Equatable {
    var title: String = ""
    var handle: String = ""
}

/// True when a space-separated granted scope string covers YouTube upload.
func hasYoutubeUploadScope(_ scope: String) -> Bool {
    let granted = scope.split(separator: " ").map(String.init)
    return granted.contains(youtubeUploadScope) && granted.contains(youtubeReadonlyScope)
}

/// The metadata the resumable upload starts with: the video's title
/// and description, category 22 (People & Blogs, like the site), as an
/// unlisted video that is not made for kids.
func youtubeUploadMetadataJSON(title: String, description: String) -> Data {
    let json: [String: Any] = [
        "snippet": ["title": title, "description": description, "categoryId": "22"],
        "status": ["privacyStatus": "unlisted", "selfDeclaredMadeForKids": false],
    ]
    // The metadata is ours, so this cannot fail; fall back to an empty
    // object rather than crashing if it ever did.
    return (try? JSONSerialization.data(withJSONObject: json)) ?? Data("{}".utf8)
}

/// The Content-Range header for one chunk: bytes offset..end-1 of total.
func youtubeContentRange(offset: Int64, endExclusive: Int64, total: Int64) -> String {
    "bytes \(offset)-\(endExclusive - 1)/\(total)"
}

/// The Content-Range header for asking YouTube where a broken upload got to.
func youtubeResumeRange(total: Int64) -> String {
    "bytes */\(total)"
}

/// Reads a resume answer's Range header ("bytes=0-123") and returns
/// the next byte to send (124), or nil when YouTube has nothing yet
/// or the header is not shaped like that — then the upload restarts
/// from the beginning. Mirrors the site's /bytes=0-(\d+)/ match.
func parseResumeOffset(_ rangeHeader: String?) -> Int64? {
    guard let header = rangeHeader?.trimmingCharacters(in: .whitespacesAndNewlines),
          !header.isEmpty else { return nil }
    let pattern = "bytes=0-(\\d+)"
    guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive),
          let match = regex.firstMatch(in: header, range: NSRange(header.startIndex..., in: header)),
          match.numberOfRanges > 1,
          let range = Range(match.range(at: 1), in: header),
          let last = Int64(header[range]) else { return nil }
    return last + 1
}

/// True when a channel handle is our shared channel (case-insensitive).
func isExpectedYoutubeChannel(_ handle: String?) -> Bool {
    handle?.lowercased().contains(expectedYoutubeChannelHandle) == true
}

/// A YouTube video ID is 11 URL-safe characters. Mirrors the server's check.
func isValidYoutubeVideoId(_ id: String) -> Bool {
    guard id.count == 11 else { return false }
    return id.allSatisfy { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
}

/// The video ID from a finished upload's answer, or nil when the
/// answer has none or it is not shaped like a video ID.
func parseYoutubeUploadVideoId(_ body: Data) -> String? {
    guard let json = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
          let id = json["id"] as? String,
          isValidYoutubeVideoId(id) else { return nil }
    return id
}

/// Google's error message from an API answer ({error: {message}}),
/// or the fallback when the answer has none — so a failed upload
/// explains itself in plain words instead of showing raw JSON.
func youtubeApiErrorMessage(_ body: Data, fallback: String) -> String {
    if let json = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
       let error = json["error"] as? [String: Any],
       let message = error["message"] as? String, !message.isEmpty {
        return message
    }
    return fallback
}

/// The title the site prefills from a picked file: the name without
/// its extension, at most 100 characters.
func videoTitleFromFileName(_ name: String) -> String {
    let withoutExtension = (name as NSString).deletingPathExtension
    let base = withoutExtension.isEmpty ? name : withoutExtension
    return String(base.prefix(100))
}

// MARK: - Site-side checks (functions/api/google-auth.js, gallery-videos.js)

/// Whether the shared server connection can upload videos yet:
/// GET /api/google-auth reports youtubeUpload from the stored
/// scope. False until the youtube-upload-scope site change is
/// merged and the shared account is connected again.
func youtubeUploadConnected() async throws -> Bool {
    try await ApiClient.shared.googleAuthStatus().youtubeUpload
}

/// Mint a token for YouTube from the server's stored connection,
/// the same way photo uploads mint a Photos token. Refuses when
/// the minted token does not carry the YouTube upload scope, so a
/// Photos-only connection fails here with a plain message instead
/// of halfway through an upload.
func mintYoutubeToken() async throws -> GoogleTokenResponse {
    let token = try await ApiClient.shared.googleToken()
    if token.accessToken.isEmpty {
        throw ApiError.server("Connect our shared Google Photos account first.")
    }
    if !hasYoutubeUploadScope(token.scope) {
        throw ApiError.server(
            "Video upload isn't connected yet. On the website, connect our shared Google Photos account again so it picks up the YouTube permission."
        )
    }
    return token
}

/// Our shared YouTube channel, from the channels list for this token.
func youtubeChannel(accessToken: String) async throws -> YoutubeChannel {
    var request = URLRequest(url: URL(string: "https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true")!)
    request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
    let (data, response) = try await URLSession.shared.data(for: request)
    guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
        throw ApiError.server(youtubeApiErrorMessage(data, fallback: "YouTube could not confirm our channel."))
    }
    guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
          let items = json["items"] as? [[String: Any]],
          let snippet = items.first?["snippet"] as? [String: Any] else {
        throw ApiError.server("This Google account has no accessible YouTube channel.")
    }
    return YoutubeChannel(
        title: snippet["title"] as? String ?? "",
        handle: snippet["customUrl"] as? String ?? ""
    )
}

/// Register a finished upload on our video shelf:
/// POST /api/youtube-videos {videoId, accessToken, album}. The site
/// verifies the video is really Unlisted before saving it.
func registerYoutubeVideo(videoId: String, accessToken: String, album: String) async throws {
    let result = try await ApiClient.shared.postJSON("api/youtube-videos", body: [
        "videoId": videoId,
        "accessToken": accessToken,
        "album": album.isEmpty ? "General" : album,
    ])
    if let error = result["error"] as? String {
        throw ApiError.server(error)
    }
    if result["ok"] as? Bool == false {
        throw ApiError.server("The upload is on YouTube, but we could not save it to our shared list.")
    }
}

// MARK: - Resumable upload engine

/// One request through a delegate session: `URLSession.upload(for:from:)`
/// reports no progress, and the video screen shows a real progress bar
/// like the site — so chunks go up through upload tasks with a delegate
/// that reports bytes sent, and the begin/resume calls through data tasks.
private final class YoutubeUploadSession: NSObject, URLSessionDataDelegate {
    private var session: URLSession?
    private var received = Data()
    private var continuation: CheckedContinuation<(Data, HTTPURLResponse), Error>?
    private var progressBase: Int64 = 0
    private var progressTotal: Int64 = 0
    private let onProgress: (Double) -> Void

    init(onProgress: @escaping (Double) -> Void) {
        self.onProgress = onProgress
        let config = URLSessionConfiguration.default
        config.httpCookieStorage = nil
        super.init()
        self.session = URLSession(configuration: config, delegate: self, delegateQueue: nil)
    }

    deinit { session?.invalidateAndCancel() }

    /// Run one request and return its body + HTTP response.
    /// `body` nil means a plain data task; otherwise an upload task
    /// (which reports progress). `progressBase` is how many bytes of
    /// the whole file are already up, so progress stays 0–1 overall.
    func perform(request: URLRequest, body: Data?, progressBase: Int64 = 0, progressTotal: Int64 = 0) async throws -> (Data, HTTPURLResponse) {
        received = Data()
        self.progressBase = progressBase
        self.progressTotal = progressTotal
        let result: (Data, HTTPURLResponse) = try await withCheckedThrowingContinuation { continuation in
            self.continuation = continuation
            if let body {
                session?.uploadTask(with: request, from: body).resume()
            } else {
                session?.dataTask(with: request).resume()
            }
        }
        return result
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didSendBodyData bytesSent: Int64, totalBytesSent: Int64, totalBytesExpectedToSend: Int64) {
        guard progressTotal > 0 else { return }
        let fraction = Double(progressBase + totalBytesSent) / Double(progressTotal)
        Task { @MainActor in self.onProgress(min(1, max(0, fraction))) }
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
        guard let http = task.response as? HTTPURLResponse else {
            continuation.resume(throwing: ApiError.badResponse)
            return
        }
        continuation.resume(returning: (received, http))
    }
}

/// Upload a video file to YouTube as Unlisted, then register it on
/// our shelf — the browser flow in gallery-videos.js, done natively:
/// start a resumable session, send 16 MB chunks with progress, and
/// resume up to 3 times after a broken connection. The file is read
/// from disk chunk by chunk, never held in memory whole. Returns
/// the YouTube video ID.
func uploadVideoToYoutube(
    accessToken: String,
    fileURL: URL,
    contentType: String,
    title: String,
    description: String,
    album: String,
    onProgress: @escaping (Double) -> Void = { _ in }
) async throws -> String {
    let total: Int64
    do {
        let values = try fileURL.resourceValues(forKeys: [.fileSizeKey])
        total = Int64(values.fileSize ?? 0)
    } catch {
        throw ApiError.server("Could not read that video file.")
    }
    guard total > 0 else { throw ApiError.server("Choose a video file first.") }

    let engine = YoutubeUploadSession(onProgress: onProgress)
    let uploadURL = try await beginYoutubeUpload(
        engine: engine, accessToken: accessToken, contentType: contentType,
        total: total, title: title, description: description
    )
    let videoId = try await uploadYoutubeChunks(
        engine: engine, accessToken: accessToken, fileURL: fileURL,
        contentType: contentType, total: total, uploadURL: uploadURL,
        onProgress: onProgress
    )
    try await registerYoutubeVideo(videoId: videoId, accessToken: accessToken, album: album)
    return videoId
}

private func beginYoutubeUpload(
    engine: YoutubeUploadSession,
    accessToken: String,
    contentType: String,
    total: Int64,
    title: String,
    description: String
) async throws -> String {
    var request = URLRequest(url: URL(string: "https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")!)
    request.httpMethod = "POST"
    request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
    request.setValue("application/json; charset=UTF-8", forHTTPHeaderField: "Content-Type")
    request.setValue("\(total)", forHTTPHeaderField: "X-Upload-Content-Length")
    request.setValue(contentType, forHTTPHeaderField: "X-Upload-Content-Type")
    let (data, http) = try await engine.perform(
        request: request, body: youtubeUploadMetadataJSON(title: title, description: description)
    )
    guard (200..<300).contains(http.statusCode) else {
        throw ApiError.server(youtubeApiErrorMessage(data, fallback: "YouTube could not start the upload."))
    }
    guard let uploadURL = http.value(forHTTPHeaderField: "Location"),
          uploadURL.hasPrefix("https://www.googleapis.com/upload/youtube/v3/videos") else {
        throw ApiError.server("YouTube did not return a valid resumable upload link.")
    }
    return uploadURL
}

private enum YoutubeResume {
    case completed(String)
    case at(Int64)
}

private func putYoutubeChunk(
    engine: YoutubeUploadSession,
    accessToken: String,
    uploadURL: String,
    fileURL: URL,
    contentType: String,
    offset: Int64,
    end: Int64,
    total: Int64
) async throws -> (status: Int, body: Data, range: String?) {
    let handle = try FileHandle(forReadingFrom: fileURL)
    defer { try? handle.close() }
    try handle.seek(toOffset: UInt64(offset))
    guard let chunk = try handle.read(upToCount: Int(end - offset)) else {
        throw ApiError.server("Could not read that video file.")
    }
    var request = URLRequest(url: URL(string: uploadURL)!)
    request.httpMethod = "PUT"
    request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
    request.setValue(contentType, forHTTPHeaderField: "Content-Type")
    request.setValue(youtubeContentRange(offset: offset, endExclusive: end, total: total), forHTTPHeaderField: "Content-Range")
    let (data, http) = try await engine.perform(request: request, body: chunk, progressBase: offset, progressTotal: total)
    return (http.statusCode, data, http.value(forHTTPHeaderField: "Range"))
}

private func queryYoutubeResume(
    engine: YoutubeUploadSession,
    accessToken: String,
    uploadURL: String,
    total: Int64
) async throws -> YoutubeResume {
    var request = URLRequest(url: URL(string: uploadURL)!)
    request.httpMethod = "PUT"
    request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
    request.setValue(youtubeResumeRange(total: total), forHTTPHeaderField: "Content-Range")
    let (data, http) = try await engine.perform(request: request, body: Data())
    if (200..<300).contains(http.statusCode) {
        guard let id = parseYoutubeUploadVideoId(data) else {
            throw ApiError.server("YouTube finished receiving the file but did not return its video ID.")
        }
        return .completed(id)
    }
    if http.statusCode == 308 {
        return .at(parseResumeOffset(http.value(forHTTPHeaderField: "Range")) ?? 0)
    }
    throw ApiError.server(youtubeApiErrorMessage(data, fallback: "Google could not resume this video (HTTP \(http.statusCode))."))
}

private func uploadYoutubeChunks(
    engine: YoutubeUploadSession,
    accessToken: String,
    fileURL: URL,
    contentType: String,
    total: Int64,
    uploadURL: String,
    onProgress: @escaping (Double) -> Void
) async throws -> String {
    var offset: Int64 = 0
    var recoveries = 0
    while offset < total {
        let end = min(offset + youtubeUploadChunkBytes, total)
        do {
            let result = try await putYoutubeChunk(
                engine: engine, accessToken: accessToken, uploadURL: uploadURL,
                fileURL: fileURL, contentType: contentType, offset: offset, end: end, total: total
            )
            recoveries = 0
            switch result.status {
            case 308:
                offset = end
            case 200...299:
                guard let id = parseYoutubeUploadVideoId(result.body) else {
                    throw ApiError.server("YouTube finished receiving the file but did not return its video ID.")
                }
                return id
            default:
                throw ApiError.server(youtubeApiErrorMessage(result.body, fallback: "YouTube stopped the upload (HTTP \(result.status))."))
            }
        } catch {
            recoveries += 1
            if recoveries > youtubeUploadMaxRecoveries {
                throw ApiError.server("\(error.localizedDescription) Google could not resume this upload after three attempts.")
            }
            try? await Task.sleep(nanoseconds: UInt64(700 * recoveries) * 1_000_000)
            let resumed: YoutubeResume
            do {
                resumed = try await queryYoutubeResume(engine: engine, accessToken: accessToken, uploadURL: uploadURL, total: total)
            } catch {
                continue
            }
            switch resumed {
            case .completed(let id):
                return id
            case .at(let next):
                offset = next
                onProgress(Double(offset) / Double(total))
            }
        }
    }
    throw ApiError.server("YouTube finished receiving the file but did not return its video ID.")
}
