import Foundation

// Gallery logic — port of the Android app's Repository.resolveGalleryPhotos
// and logic/Stickers.kt, and the website's gallery.js.
//
// The list renders before the slow Google URLs resolve: GET /api/gallery
// answers with the photos and folders straight away (B2 photos already
// carry signed URLs; Google Photos photos arrive with empty URLs), and
// the screen then resolves the Google ones in the background with a
// server-minted token + mediaItems:batchGet, dropping any tile Google
// can no longer find.

/// A gallery photo with usable image URLs.
struct ResolvedPhoto: Identifiable {
    let photo: GalleryPhoto
    let thumbUrl: String
    let fullUrl: String
    var id: String { photo.path }
}

/// Resolve a raw gallery list against Google base URLs (mediaItemId ->
/// baseUrl). Google Photos photos with no base URL are dropped; B2
/// photos use the signed URLs the server already gave them.
func resolveGalleryPhotos(_ photos: [GalleryPhoto], baseUrls: [String: String]) -> [ResolvedPhoto] {
    photos.compactMap { photo in
        switch photo.provider {
        case "google-photos":
            guard let base = baseUrls[photo.mediaItemId], !base.isEmpty else { return nil }
            return ResolvedPhoto(photo: photo, thumbUrl: "\(base)=w400-h400", fullUrl: "\(base)=d")
        default:
            if photo.url.isEmpty && photo.fullUrl.isEmpty { return nil }
            return ResolvedPhoto(
                photo: photo,
                thumbUrl: photo.url.isEmpty ? photo.fullUrl : photo.url,
                fullUrl: photo.fullUrl.isEmpty ? photo.url : photo.fullUrl
            )
        }
    }
}

/// The gallery expands one photo per album, so the same id can appear
/// several times — count distinct photos, like the site does.
func distinctGalleryPhotos(_ photos: [GalleryPhoto]) -> [GalleryPhoto] {
    var seen: Set<String> = []
    return photos.filter { photo in
        guard !seen.contains(photo.id) else { return false }
        seen.insert(photo.id)
        return true
    }
}

// MARK: - Photo stickers (logic/Stickers.kt, logic/Cutout.kt)

/// The sticker-import server limit is on the whole data URL string.
let stickerDataUrlLimit = 350_000

/// Downscale steps for a whole-photo sticker, longest side first.
let stickerSizeSteps = [512, 384, 256, 192]

/// Longest side of a cut-out, like the Android app's CUTOUT_MAX_SIDE.
let cutoutMaxSide = 512

func stickerDownscaleSize(width: Int, height: Int, maxSide: Int) -> (width: Int, height: Int) {
    let w = max(1, width)
    let h = max(1, height)
    let limit = max(1, maxSide)
    let longest = max(w, h)
    guard longest > limit else { return (w, h) }
    let scale = Double(limit) / Double(longest)
    return (max(1, Int(Double(w) * scale)), max(1, Int(Double(h) * scale)))
}

func stickerDataUrlFits(_ dataUrl: String, limit: Int = stickerDataUrlLimit) -> Bool {
    dataUrl.count <= limit
}

func stickerSizeStepForAttempt(_ attempt: Int) -> Int? {
    guard attempt >= 0, attempt < stickerSizeSteps.count else { return nil }
    return stickerSizeSteps[attempt]
}

/// A name for the sticker made from this photo.
func stickerNameFor(_ photo: GalleryPhoto) -> String {
    if !photo.name.isEmpty { return photo.name }
    let album = photo.album.trimmingCharacters(in: .whitespaces)
    return album.isEmpty ? "Our memory" : "\(album) memory"
}
