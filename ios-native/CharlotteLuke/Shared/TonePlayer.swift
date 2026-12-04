import AVFoundation
import Foundation

// TonePlayer — the site's little game sounds, generated, no bundled
// audio files. bubble-pop.html plays a fresh triangle tone at
// 400 + combo*30 Hz per pop, a two-note square jingle for power-ups
// (660 then 880 Hz), and a two-note sine ending (330 then 220 Hz).
// AVAudioEngine + a source node renders the same tones natively.
//
// The engine starts lazily on first play (creating it is cheap, but
// there is no reason to hold audio hardware before a game starts)
// and stops when the player is released. Each tone is its own source
// node, detached when the tone ends, so overlapping tones mix.

final class TonePlayer {
    enum Wave { case sine, triangle, square }

    /// Per-tone render state, kept in a box so the render block (which
    /// runs on the audio thread, buffer after buffer) keeps one
    /// continuous phase instead of restarting each buffer.
    private final class ToneState {
        var phase: Double = 0
        var rendered: Int = 0
        let totalFrames: Int
        let frequency: Double
        let wave: Wave
        let volume: Float

        init(frequency: Double, duration: Double, wave: Wave, volume: Float) {
            self.frequency = frequency
            self.wave = wave
            self.volume = volume
            self.totalFrames = max(1, Int(duration * 44100))
        }
    }

    private var engine: AVAudioEngine?
    private let lock = NSLock()

    /// Play one tone. Fire-and-forget; overlapping tones mix.
    func tone(frequency: Double, duration: Double, wave: Wave = .sine, volume: Float = 0.08) {
        let state = ToneState(frequency: frequency, duration: duration, wave: wave, volume: volume)
        let format = AVAudioFormat(standardFormatWithSampleRate: 44100, channels: 1)!
        let source = AVAudioSourceNode { _, _, frameCount, audioBufferList -> OSStatus in
            let ablPointer = UnsafeMutableAudioBufferListPointer(audioBufferList)
            guard let raw = ablPointer[0].mData else { return noErr }
            let samples = raw.assumingMemoryBound(to: Float.self)
            let sampleRate = 44100.0
            let step = 2 * Double.pi * state.frequency / sampleRate
            for frame in 0..<Int(frameCount) {
                let value: Double
                switch state.wave {
                case .sine:
                    value = sin(state.phase)
                case .triangle:
                    value = (2 / Double.pi) * asin(sin(state.phase))
                case .square:
                    value = sin(state.phase) >= 0 ? 1 : -1
                }
                state.phase += step
                if state.phase > 2 * Double.pi { state.phase -= 2 * Double.pi }
                // Short fade across the whole tone so it ends cleanly.
                let progress = Double(state.rendered) / Double(state.totalFrames)
                let envelope = pow(max(0, 1 - progress), 2)
                samples[frame] = Float(value * envelope) * state.volume
                state.rendered += 1
            }
            return noErr
        }
        lock.lock()
        let engine = ensureEngineLocked()
        engine.attach(source)
        engine.connect(source, to: engine.mainMixerNode, format: format)
        lock.unlock()
        DispatchQueue.main.asyncAfter(deadline: .now() + duration) { [weak self, weak source] in
            guard let self, let source else { return }
            self.lock.lock()
            defer { self.lock.unlock() }
            self.engine?.detach(source)
        }
    }

    /// The Bubble Pop pop sound: triangle, pitched up with the combo.
    func pop(combo: Int) {
        tone(frequency: bubblePopToneHz(combo: combo), duration: 0.12, wave: .triangle)
    }

    /// The Bubble Pop power-up jingle: two square notes.
    func powerUp() {
        tone(frequency: 660, duration: 0.18, wave: .square)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { [weak self] in
            self?.tone(frequency: 880, duration: 0.18, wave: .square)
        }
    }

    /// The Bubble Pop ending: two sine notes, falling.
    func gameOver() {
        tone(frequency: 330, duration: 0.3, wave: .sine)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) { [weak self] in
            self?.tone(frequency: 220, duration: 0.4, wave: .sine)
        }
    }

    func release() {
        lock.lock()
        defer { lock.unlock() }
        engine?.stop()
        engine = nil
    }

    private func ensureEngineLocked() -> AVAudioEngine {
        if let engine { return engine }
        let engine = AVAudioEngine()
        try? engine.start()
        self.engine = engine
        return engine
    }
}
