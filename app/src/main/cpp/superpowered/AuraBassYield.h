// Aura Hi-Res — bass yield (row 2342). Original code written for this app (GPL-3.0, like the app).
//
// The song already arrives at full scale, so the bass Aura adds (equalizer, Tidal signature, low-volume loudness) does not
// fit, and the true-peak limiter after this stage used to lower the WHOLE song, voice included, on every bass note. Here
// only the low band gives way, and only by what does not fit:
//
//     out = in - k x LP(in)       0 <= k <= 1 - 1 / boost
//
//  1. LP is a 4th-order Bessel low-pass (160 Hz): flat group delay, so delaying the input by it lines both up.
//  2. k is what each peak over the ceiling needs, up to a limit: about what Aura adds to the bass at its highest point
//     (kByProbeHz), one cut for the whole band, so away from that point the song's own bass can go down a little too.
//  3. LOOKAHEAD 4 ms: maximum over the window, then a moving average, so k is there when the peak is. RELEASE 80 ms.
//
// k = 0 is a bit-exact delayed copy. The delay is the same with the stage on or off, so switching it drops no samples.
// No allocation in process(), no locks, no syscalls. MUST mirror AuraBassYieldMirror.kt (BassYieldTest pins both).
#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <vector>

namespace aura {

constexpr double kByCutoffHz = 160.0;
constexpr double kByLookaheadMs = 4.0;
constexpr double kByReleaseMs = 80.0;
constexpr double kByCeilingDbfs = -1.2;      // just under the limiter's -1 dBTP, so it does not have to act

// How far the bass may go down is measured at these frequencies: the most Aura adds at any of them, plus the margin.
constexpr int kByProbes = 4;
constexpr double kByProbeHz[kByProbes] = {40.0, 60.0, 80.0, 100.0};
constexpr double kByTidalDb[kByProbes] = {0.69, 0.48, 0.33, 0.21};   // the Tidal signature's shelves there
constexpr double kByMarginDb = 0.6;

/// Gain in dB at `hz` of a biquad given as {b0, b1, b2, a1, a2} (a0 = 1).
inline double biquadGainDb(const double c[5], double hz, double fs) {
    const double w = 2.0 * 3.14159265358979323846 * hz / fs;
    const double c1 = std::cos(w), c2 = std::cos(2.0 * w), s1 = std::sin(w), s2 = std::sin(2.0 * w);
    const double nr = c[0] + c[1] * c1 + c[2] * c2, ni = c[1] * s1 + c[2] * s2;
    const double dr = 1.0 + c[3] * c1 + c[4] * c2, di = c[3] * s1 + c[4] * s2;
    return 10.0 * std::log10(std::max(1e-12, (nr * nr + ni * ni) / std::max(1e-12, dr * dr + di * di)));
}

class BassYield {
public:
    static constexpr int kMaxChannels = 8;

    explicit BassYield(unsigned int samplerate) {
        const double fs = (samplerate < 8000u) ? 48000.0 : (double) samplerate;
        const double pi = 3.14159265358979323846;
        // Bessel 4: frequency factor (-3 dB at 1) and Q of its two sections.
        const double factor[2] = {1.4302, 1.6034}, q[2] = {0.5219, 0.8055};
        double groupDelay = 0.0;
        for (int s = 0; s < 2; ++s) {
            const double w = 2.0 * pi * kByCutoffHz * factor[s] / fs;
            const double alpha = std::sin(w) / (2.0 * q[s]), a0 = 1.0 + alpha;
            b0[s] = (1.0 - std::cos(w)) / 2.0 / a0;
            a1[s] = -2.0 * std::cos(w) / a0;
            a2[s] = (1.0 - alpha) / a0;
            groupDelay += 1.0 / (q[s] * w);
        }
        align = (int) std::lround(groupDelay);
        lookahead = (int) std::lround(fs * kByLookaheadMs / 1000.0);
        releaseCoef = 1.0 - std::exp(-1.0 / (fs * kByReleaseMs / 1000.0));
        ceiling = std::pow(10.0, kByCeilingDbfs / 20.0);
        capacity = align + lookahead;
        in.resize((size_t) capacity * kMaxChannels);
        low.resize((size_t) capacity * kMaxChannels);
        dqVal.resize((size_t) lookahead + 1);
        dqIdx.resize((size_t) lookahead + 1);
        ring.resize((size_t) lookahead);
        reset();
    }

    void reset() {
        std::memset(z, 0, sizeof(z));
        std::fill(in.begin(), in.end(), 0.0f);
        std::fill(low.begin(), low.end(), 0.0f);
        std::fill(ring.begin(), ring.end(), 0.0);
        sum = held = 0.0;
        pos = ringPos = dqHead = dqCount = 0;
        counter = 0;
        idle = true;
    }

    /// Frames the audio is delayed, always.
    int latencyFrames() const { return align + lookahead - 1; }

    /// How far the bass may go down, about the boost Aura adds to it, in dB. 0 or less = the stage only delays.
    void setBoostDb(double boostDb) { maxCut = boostDb > 0.0 ? 1.0 - std::pow(10.0, -boostDb / 20.0) : 0.0; }

    /// In place, interleaved. More than kMaxChannels channels is left untouched, like the limiter.
    void process(float* data, int frames, int channels) { run(data, frames, channels, maxCut); }

    /// Chain off: the same delay; nothing new gives way and what was giving way comes back.
    void passThrough(float* data, int frames, int channels) { run(data, frames, channels, 0.0); }

private:
    void run(float* data, int frames, int channels, double cut) {
        if (channels < 1 || channels > kMaxChannels) return;
        const int dqSize = lookahead + 1;
        if (cut > 0.0) idle = false;
        for (int i = 0; i < frames; ++i) {
            float* frame = data + (size_t) i * channels;
            float* inNow = &in[(size_t) pos * kMaxChannels];
            float* lowNow = &low[(size_t) pos * kMaxChannels];
            int peakPos = pos - align;
            if (peakPos < 0) peakPos += capacity;
            const float* aligned = &in[(size_t) peakPos * kMaxChannels];
            // The oldest frame leaves before the new one takes its place in the ring.
            int outPos = pos + 1;
            if (outPos >= capacity) outPos -= capacity;
            if (idle) {
                // Nothing may give way and nothing is: only the delay runs (battery).
                for (int ch = 0; ch < channels; ++ch) {
                    inNow[ch] = frame[ch];
                    frame[ch] = in[(size_t) outPos * kMaxChannels + ch];
                }
                pos = outPos;
                continue;
            }
            double need = 0.0;
            for (int ch = 0; ch < channels; ++ch) {
                const double x = frame[ch];
                inNow[ch] = frame[ch];
                double y = x;
                for (int s = 0; s < 2; ++s) {
                    const double o = b0[s] * y + z[s][0][ch];
                    z[s][0][ch] = 2.0 * b0[s] * y - a1[s] * o + z[s][1][ch];
                    z[s][1][ch] = b0[s] * y - a2[s] * o;
                    y = o;
                }
                if (!(std::fabs(y) < 1e6)) {
                    // One NaN or Inf sample must not stay in the filter for the rest of the song.
                    for (int s = 0; s < 2; ++s) z[s][0][ch] = z[s][1][ch] = 0.0;
                    y = 0.0;
                }
                lowNow[ch] = (float) y;
                const double v = aligned[ch], over = std::fabs(v) - ceiling;
                const double toward = v > 0.0 ? y : -y;
                if (cut > 0.0 && over > 0.0 && toward > 1e-6) {
                    double k = over / toward;
                    if (k > cut) k = cut;
                    if (k > need) need = k;
                }
            }

            // Maximum over the lookahead (monotonic deque), release, moving average.
            while (dqCount > 0 && dqVal[(size_t) ((dqHead + dqCount - 1) % dqSize)] <= need) --dqCount;
            dqVal[(size_t) ((dqHead + dqCount) % dqSize)] = need;
            dqIdx[(size_t) ((dqHead + dqCount) % dqSize)] = counter;
            ++dqCount;
            while (dqIdx[(size_t) dqHead] <= counter - lookahead) {
                dqHead = (dqHead + 1) % dqSize;
                --dqCount;
            }
            const double hold = dqVal[(size_t) dqHead];
            held = hold > held ? hold : held + (hold - held) * releaseCoef;
            if (hold <= 0.0 && held < 1e-7) held = 0.0;
            sum += held - ring[(size_t) ringPos];
            ring[(size_t) ringPos] = held;
            if (++ringPos == lookahead) {
                // Recomputed once per lap so it cannot drift, and comes back to exactly 0.
                ringPos = 0;
                sum = 0.0;
                for (int n = 0; n < lookahead; ++n) sum += ring[(size_t) n];
            }
            const double k = sum / (double) lookahead;

            const float* outIn = &in[(size_t) outPos * kMaxChannels];
            int lowPos = outPos + align;
            if (lowPos >= capacity) lowPos -= capacity;
            const float* outLow = &low[(size_t) lowPos * kMaxChannels];
            for (int ch = 0; ch < channels; ++ch) {
                frame[ch] = k < 1e-9 ? outIn[ch] : (float) ((double) outIn[ch] - k * (double) outLow[ch]);
            }
            pos = outPos;
            ++counter;
            if (cut <= 0.0 && held == 0.0 && sum == 0.0) settle();
        }
        // Silence: no denormals left in the filters.
        for (int s = 0; s < 2; ++s)
            for (int n = 0; n < 2; ++n)
                for (int ch = 0; ch < channels; ++ch) if (std::fabs(z[s][n][ch]) < 1e-15) z[s][n][ch] = 0.0;
    }

    /// Everything but the delay line back to its start, for the next time something may give way.
    void settle() {
        std::memset(z, 0, sizeof(z));
        std::fill(low.begin(), low.end(), 0.0f);
        std::fill(ring.begin(), ring.end(), 0.0);
        ringPos = dqHead = dqCount = 0;
        idle = true;
    }

    double b0[2], a1[2], a2[2];
    double z[2][2][kMaxChannels];
    double releaseCoef = 0.0, ceiling = 0.87, maxCut = 0.0;
    int align = 0, lookahead = 1, capacity = 1;
    std::vector<float> in, low;
    std::vector<double> dqVal, ring;
    std::vector<int64_t> dqIdx;
    double sum = 0.0, held = 0.0;
    int pos = 0, ringPos = 0, dqHead = 0, dqCount = 0;
    int64_t counter = 0;
    bool idle = true;
};

} // namespace aura
