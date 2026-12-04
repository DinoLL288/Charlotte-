import Foundation
import Vision
import CoreImage
import UniformTypeIdentifiers
import ImageIO

// Photo stickers: turn any gallery photo into a sticker, with the
// background cut out. iOS 17 / macOS 14 have Vision's foreground
// instance mask (VNGenerateForegroundInstanceMaskRequest) built in —
// no model to download, no external dependency. When the mask is
// unavailable (or finds no subject) the caller falls back to the
// whole photo, exactly like the website does — never a crash, never
// a silently faked cut-out: the caller is told it fell back.

/// The foreground of `image` on a transparent background, or nil when
/// Vision could not cut it out (no subject found, or the request
/// failed on this device).
func foregroundCutoutImage(from image: CGImage) async -> CGImage? {
    let request = VNGenerateForegroundInstanceMaskRequest()
    let handler = VNImageRequestHandler(cgImage: image, options: [:])
    do {
        try handler.perform([request])
    } catch {
        return nil
    }
    guard let observation = request.results?.first as? VNInstanceMaskObservation else {
        return nil
    }
    do {
        let maskBuffer = try observation.generateScaledMaskForImage(
            forInstances: observation.allInstances, from: handler)
        let mask = CIImage(cvPixelBuffer: maskBuffer)
        let foreground = CIImage(cgImage: image)
        guard let blend = CIFilter(name: "CIBlendWithMask") else { return nil }
        blend.setValue(foreground, forKey: kCIInputImageKey)
        blend.setValue(CIImage.empty(), forKey: kCIInputBackgroundImageKey)
        blend.setValue(mask, forKey: kCIInputMaskImageKey)
        guard let output = blend.outputImage else { return nil }
        return CIContext().createCGImage(output, from: output.extent)
    } catch {
        return nil
    }
}

/// Downscale a CGImage so its longest side is at most `maxSide`,
/// keeping the aspect ratio. Returns the original when it already fits.
func downscaledCGImage(_ image: CGImage, maxSide: Int) -> CGImage? {
    let (width, height) = stickerDownscaleSize(width: image.width, height: image.height, maxSide: maxSide)
    guard width != image.width || height != image.height else { return image }
    guard let context = CGContext(
        data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
        space: CGColorSpaceCreateDeviceRGB(),
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
    ) else { return nil }
    context.interpolationQuality = .high
    context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
    return context.makeImage()
}

/// A CGImage as a PNG data URL (keeps transparency — for cut-outs).
func pngDataURL(for image: CGImage) -> String? {
    let data = NSMutableData()
    guard let destination = CGImageDestinationCreateWithData(
        data as CFMutableData, UTType.png.identifier as CFString, 1, nil) else { return nil }
    CGImageDestinationAddImage(destination, image, nil)
    guard CGImageDestinationFinalize(destination) else { return nil }
    return "data:image/png;base64,\((data as Data).base64EncodedString())"
}

/// A CGImage as a JPEG data URL (smaller — for whole photos).
func jpegDataURL(for image: CGImage, quality: Double = 0.85) -> String? {
    let data = NSMutableData()
    guard let destination = CGImageDestinationCreateWithData(
        data as CFMutableData, UTType.jpeg.identifier as CFString, 1, nil) else { return nil }
    let options = [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary
    CGImageDestinationAddImage(destination, image, options)
    guard CGImageDestinationFinalize(destination) else { return nil }
    return "data:image/jpeg;base64,\((data as Data).base64EncodedString())"
}

/// Decode image bytes (JPEG/PNG/WebP/GIF/AVIF) to a CGImage.
func cgImage(from data: Data) -> CGImage? {
    guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
    return CGImageSourceCreateImageAtIndex(source, 0, nil)
}
