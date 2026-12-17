#include <algorithm>
#include <cstdint>
#include <cstring>
#include <jni.h>

#if defined(__ARM_NEON) || defined(__aarch64__)
#include <arm_neon.h>
#define NEMURI_HAS_NEON 1
#else
#define NEMURI_HAS_NEON 0
#endif

namespace {

inline int reflectCoord(int coord, int size) {
	if (size <= 1) return 0;
	if (coord < 0) coord = -coord;
	if (coord >= size) {
		coord = 2 * size - 2 - coord;
		if (coord < 0) coord = 0;
		if (coord >= size) coord = size - 1;
	}
	return coord;
}

inline int clampCoord(int v, int maxExclusive) {
	if (v < 0) return 0;
	if (v >= maxExclusive) return maxExclusive - 1;
	return v;
}

inline uint8_t floatToByte(float v) {
	int iv = static_cast<int>(v * 255.0f + 0.5f);
	if (iv < 0) return 0;
	if (iv > 255) return 255;
	return static_cast<uint8_t>(iv);
}

inline uint16_t floatToHalfBits(float value) {
	uint32_t fBits;
	std::memcpy(&fBits, &value, sizeof(fBits));
	const uint32_t sign = (fBits >> 16) & 0x8000u;
	uint32_t mant = fBits & 0x007FFFFFu;
	int32_t exp = static_cast<int32_t>((fBits >> 23) & 0xFFu);
	if (exp == 0xFF) {
		// NaN or Inf
		return static_cast<uint16_t>(sign | 0x7C00u | (mant != 0 ? 0x0200u : 0u));
	}
	int32_t halfExp = exp - 127 + 15;
	if (halfExp >= 31) {
		return static_cast<uint16_t>(sign | 0x7C00u);
	}
	if (halfExp <= 0) {
		if (halfExp < -10) {
			return static_cast<uint16_t>(sign);
		}
		mant |= 0x00800000u;
		const int shift = 14 - halfExp;
		uint32_t sub = mant >> shift;
		if ((mant >> (shift - 1)) & 1u) {
			sub += 1u;
		}
		return static_cast<uint16_t>(sign | sub);
	}
	uint32_t halfMant = mant >> 13;
	if (mant & 0x00001000u) {
		halfMant += 1u;
		if (halfMant & 0x0400u) {
			halfMant = 0u;
			halfExp += 1;
			if (halfExp >= 31) {
				return static_cast<uint16_t>(sign | 0x7C00u);
			}
		}
	}
	return static_cast<uint16_t>(sign | (static_cast<uint32_t>(halfExp) << 10) | (halfMant & 0x03FFu));
}

inline float halfBitsToFloat(uint16_t h) {
	const uint32_t sign = (static_cast<uint32_t>(h) & 0x8000u) << 16;
	const uint32_t exp = (static_cast<uint32_t>(h) >> 10) & 0x1Fu;
	const uint32_t mant = static_cast<uint32_t>(h) & 0x03FFu;
	uint32_t fBits;
	if (exp == 0u) {
		if (mant == 0u) {
			fBits = sign;
		} else {
			uint32_t m = mant;
			uint32_t e = 127u - 15u + 1u;
			while ((m & 0x0400u) == 0u) {
				m <<= 1;
				--e;
			}
			m &= 0x03FFu;
			fBits = sign | (e << 23) | (m << 13);
		}
	} else if (exp == 31u) {
		fBits = sign | 0x7F800000u | (mant << 13);
	} else {
		fBits = sign | ((exp - 15u + 127u) << 23) | (mant << 13);
	}
	float out;
	std::memcpy(&out, &fBits, sizeof(out));
	return out;
}

inline uint8_t halfToByte(uint16_t h) {
	return floatToByte(halfBitsToFloat(h));
}

const uint16_t* getByteToHalfLut() {
	static uint16_t lut[256];
	static bool initialized = false;
	if (!initialized) {
		for (int i = 0; i < 256; ++i) {
			lut[i] = floatToHalfBits(static_cast<float>(i) / 255.0f);
		}
		initialized = true;
	}
	return lut;
}

inline jint blendArgb(jint dstArgb, uint32_t nr, uint32_t ng, uint32_t nb, float w) {
	const uint32_t d = static_cast<uint32_t>(dstArgb);
	const float dr = static_cast<float>((d >> 16) & 0xFFu);
	const float dg = static_cast<float>((d >> 8) & 0xFFu);
	const float db = static_cast<float>(d & 0xFFu);
	const float inv = 1.0f - w;
	const uint32_t r = static_cast<uint32_t>(std::min(255, std::max(0, static_cast<int>(dr * inv + static_cast<float>(nr) * w + 0.5f))));
	const uint32_t g = static_cast<uint32_t>(std::min(255, std::max(0, static_cast<int>(dg * inv + static_cast<float>(ng) * w + 0.5f))));
	const uint32_t b = static_cast<uint32_t>(std::min(255, std::max(0, static_cast<int>(db * inv + static_cast<float>(nb) * w + 0.5f))));
	return static_cast<jint>(0xFF000000u | (r << 16) | (g << 8) | b);
}

void unpackNchwCoreToArgb(
	const float* outFloat,
	int outW,
	int outH,
	int outPlane,
	int modelScale,
	int coreStartX,
	int coreStartY,
	int cw,
	int ch,
	int dstX0,
	int dstY0,
	int dstW,
	int dstH,
	int targetScale,
	int featherX,
	int featherY,
	jint* dstPixels
) {
	const int outTileW = std::min(cw * targetScale, dstW - dstX0);
	const int outTileH = std::min(ch * targetScale, dstH - dstY0);
	if (outTileW <= 0 || outTileH <= 0) return;

	const float* planeR = outFloat;
	const float* planeG = outFloat + outPlane;
	const float* planeB = outFloat + outPlane * 2;
	constexpr uint32_t kAlphaMask = 0xFF000000u;

	if (modelScale == 2) {
		for (int oy = 0; oy < outTileH; ++oy) {
			const int sy = clampCoord(coreStartY + oy, outH);
			const int outRow = sy * outW;
			jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW + dstX0;
			int ox = 0;
#if NEMURI_HAS_NEON
			if (coreStartX >= 0 && coreStartX + outTileW <= outW) {
				const float32x4_t scale255 = vdupq_n_f32(255.0f);
				const float32x4_t half = vdupq_n_f32(0.5f);
				const float32x4_t zero = vdupq_n_f32(0.0f);
				const float32x4_t max255 = vdupq_n_f32(255.0f);
				const int32x4_t alphaVec = vdupq_n_s32(static_cast<int32_t>(kAlphaMask));
				const int base = outRow + coreStartX;
				for (; ox + 4 <= outTileW; ox += 4) {
					const float32x4_t rf = vminq_f32(vmaxq_f32(vmlaq_f32(half, vld1q_f32(planeR + base + ox), scale255), zero), max255);
					const float32x4_t gf = vminq_f32(vmaxq_f32(vmlaq_f32(half, vld1q_f32(planeG + base + ox), scale255), zero), max255);
					const float32x4_t bf = vminq_f32(vmaxq_f32(vmlaq_f32(half, vld1q_f32(planeB + base + ox), scale255), zero), max255);
					const int32x4_t ri = vshlq_n_s32(vcvtq_s32_f32(rf), 16);
					const int32x4_t gi = vshlq_n_s32(vcvtq_s32_f32(gf), 8);
					const int32x4_t bi = vcvtq_s32_f32(bf);
					const int32x4_t argb = vorrq_s32(vorrq_s32(alphaVec, ri), vorrq_s32(gi, bi));
					vst1q_s32(reinterpret_cast<int32_t*>(dstRow + ox), argb);
				}
			}
#endif
			for (; ox < outTileW; ++ox) {
				const int sx = clampCoord(coreStartX + ox, outW);
				const int idx = outRow + sx;
				const uint32_t r = floatToByte(planeR[idx]);
				const uint32_t g = floatToByte(planeG[idx]);
				const uint32_t b = floatToByte(planeB[idx]);
				dstRow[ox] = static_cast<jint>(kAlphaMask | (r << 16) | (g << 8) | b);
			}
		}

		// Feathered overlap blend along interior top/left seams to eliminate tile boundary lines
		const int fx = (dstX0 > 0 && coreStartX > 0) ? std::min(featherX, std::min(dstX0, coreStartX)) : 0;
		const int fy = (dstY0 > 0 && coreStartY > 0) ? std::min(featherY, std::min(dstY0, coreStartY)) : 0;
		if (fx > 0) {
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = 0; oy < outTileH; ++oy) {
				const int sy = clampCoord(coreStartY + oy, outH);
				const int outRow = sy * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				for (int ox = -fx; ox < 0; ++ox) {
					const int sx = clampCoord(coreStartX + ox, outW);
					const int idx = outRow + sx;
					const float w = static_cast<float>(ox + fx + 1) / denomX;
					dstRow[dstX0 + ox] = blendArgb(
						dstRow[dstX0 + ox],
						floatToByte(planeR[idx]),
						floatToByte(planeG[idx]),
						floatToByte(planeB[idx]),
						w
					);
				}
			}
		}
		if (fy > 0) {
			const float denomY = static_cast<float>(fy + 1);
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = -fy; oy < 0; ++oy) {
				const int sy = clampCoord(coreStartY + oy, outH);
				const int outRow = sy * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				const float wy = static_cast<float>(oy + fy + 1) / denomY;
				for (int ox = -fx; ox < outTileW; ++ox) {
					const int sx = clampCoord(coreStartX + ox, outW);
					const int idx = outRow + sx;
					const float wx = (ox < 0 && fx > 0) ? (static_cast<float>(ox + fx + 1) / denomX) : 1.0f;
					dstRow[dstX0 + ox] = blendArgb(
						dstRow[dstX0 + ox],
						floatToByte(planeR[idx]),
						floatToByte(planeG[idx]),
						floatToByte(planeB[idx]),
						wy * wx
					);
				}
			}
		}
	} else if (modelScale == 4) {
		for (int oy = 0; oy < outTileH; ++oy) {
			const int sy0 = clampCoord(coreStartY + oy * 2, outH);
			const int sy1 = clampCoord(sy0 + 1, outH);
			const int row0 = sy0 * outW;
			const int row1 = sy1 * outW;
			jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW + dstX0;
			for (int ox = 0; ox < outTileW; ++ox) {
				const int sx0 = clampCoord(coreStartX + ox * 2, outW);
				const int sx1 = clampCoord(sx0 + 1, outW);
				const int i00 = row0 + sx0;
				const int i01 = row0 + sx1;
				const int i10 = row1 + sx0;
				const int i11 = row1 + sx1;
				const float rAvg = (planeR[i00] + planeR[i01] + planeR[i10] + planeR[i11]) * 0.25f;
				const float gAvg = (planeG[i00] + planeG[i01] + planeG[i10] + planeG[i11]) * 0.25f;
				const float bAvg = (planeB[i00] + planeB[i01] + planeB[i10] + planeB[i11]) * 0.25f;
				dstRow[ox] = static_cast<jint>(
					kAlphaMask |
					(static_cast<uint32_t>(floatToByte(rAvg)) << 16) |
					(static_cast<uint32_t>(floatToByte(gAvg)) << 8) |
					static_cast<uint32_t>(floatToByte(bAvg))
				);
			}
		}

		// Feathered overlap blend for 4x -> 2x box-downsampled tiles
		const int fx = (dstX0 > 0 && coreStartX >= 2) ? std::min(featherX, std::min(dstX0, coreStartX / 2)) : 0;
		const int fy = (dstY0 > 0 && coreStartY >= 2) ? std::min(featherY, std::min(dstY0, coreStartY / 2)) : 0;
		if (fx > 0) {
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = 0; oy < outTileH; ++oy) {
				const int sy0 = clampCoord(coreStartY + oy * 2, outH);
				const int sy1 = clampCoord(sy0 + 1, outH);
				const int row0 = sy0 * outW;
				const int row1 = sy1 * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				for (int ox = -fx; ox < 0; ++ox) {
					const int sx0 = clampCoord(coreStartX + ox * 2, outW);
					const int sx1 = clampCoord(sx0 + 1, outW);
					const int i00 = row0 + sx0;
					const int i01 = row0 + sx1;
					const int i10 = row1 + sx0;
					const int i11 = row1 + sx1;
					const uint8_t r = floatToByte((planeR[i00] + planeR[i01] + planeR[i10] + planeR[i11]) * 0.25f);
					const uint8_t g = floatToByte((planeG[i00] + planeG[i01] + planeG[i10] + planeG[i11]) * 0.25f);
					const uint8_t b = floatToByte((planeB[i00] + planeB[i01] + planeB[i10] + planeB[i11]) * 0.25f);
					const float w = static_cast<float>(ox + fx + 1) / denomX;
					dstRow[dstX0 + ox] = blendArgb(dstRow[dstX0 + ox], r, g, b, w);
				}
			}
		}
		if (fy > 0) {
			const float denomY = static_cast<float>(fy + 1);
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = -fy; oy < 0; ++oy) {
				const int sy0 = clampCoord(coreStartY + oy * 2, outH);
				const int sy1 = clampCoord(sy0 + 1, outH);
				const int row0 = sy0 * outW;
				const int row1 = sy1 * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				const float wy = static_cast<float>(oy + fy + 1) / denomY;
				for (int ox = -fx; ox < outTileW; ++ox) {
					const int sx0 = clampCoord(coreStartX + ox * 2, outW);
					const int sx1 = clampCoord(sx0 + 1, outW);
					const int i00 = row0 + sx0;
					const int i01 = row0 + sx1;
					const int i10 = row1 + sx0;
					const int i11 = row1 + sx1;
					const uint8_t r = floatToByte((planeR[i00] + planeR[i01] + planeR[i10] + planeR[i11]) * 0.25f);
					const uint8_t g = floatToByte((planeG[i00] + planeG[i01] + planeG[i10] + planeG[i11]) * 0.25f);
					const uint8_t b = floatToByte((planeB[i00] + planeB[i01] + planeB[i10] + planeB[i11]) * 0.25f);
					const float wx = (ox < 0 && fx > 0) ? (static_cast<float>(ox + fx + 1) / denomX) : 1.0f;
					dstRow[dstX0 + ox] = blendArgb(dstRow[dstX0 + ox], r, g, b, wy * wx);
				}
			}
		}
	} else {
		for (int oy = 0; oy < outTileH; ++oy) {
			const int sy = clampCoord(coreStartY + oy / targetScale, outH);
			const int outRow = sy * outW;
			jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW + dstX0;
			for (int ox = 0; ox < outTileW; ++ox) {
				const int sx = clampCoord(coreStartX + ox / targetScale, outW);
				const int idx = outRow + sx;
				dstRow[ox] = static_cast<jint>(
					kAlphaMask |
					(static_cast<uint32_t>(floatToByte(planeR[idx])) << 16) |
					(static_cast<uint32_t>(floatToByte(planeG[idx])) << 8) |
					static_cast<uint32_t>(floatToByte(planeB[idx]))
				);
			}
		}
	}
}

void unpackNchwHalfCoreToArgb(
	const uint16_t* outHalf,
	int outW,
	int outH,
	int outPlane,
	int modelScale,
	int coreStartX,
	int coreStartY,
	int cw,
	int ch,
	int dstX0,
	int dstY0,
	int dstW,
	int dstH,
	int targetScale,
	int featherX,
	int featherY,
	jint* dstPixels
) {
	const int outTileW = std::min(cw * targetScale, dstW - dstX0);
	const int outTileH = std::min(ch * targetScale, dstH - dstY0);
	if (outTileW <= 0 || outTileH <= 0) return;

	const uint16_t* planeR = outHalf;
	const uint16_t* planeG = outHalf + outPlane;
	const uint16_t* planeB = outHalf + outPlane * 2;
	constexpr uint32_t kAlphaMask = 0xFF000000u;

	if (modelScale == 2) {
		for (int oy = 0; oy < outTileH; ++oy) {
			const int sy = clampCoord(coreStartY + oy, outH);
			const int outRow = sy * outW;
			jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW + dstX0;
			for (int ox = 0; ox < outTileW; ++ox) {
				const int sx = clampCoord(coreStartX + ox, outW);
				const int idx = outRow + sx;
				const uint32_t r = halfToByte(planeR[idx]);
				const uint32_t g = halfToByte(planeG[idx]);
				const uint32_t b = halfToByte(planeB[idx]);
				dstRow[ox] = static_cast<jint>(kAlphaMask | (r << 16) | (g << 8) | b);
			}
		}

		const int fx = (dstX0 > 0 && coreStartX > 0) ? std::min(featherX, std::min(dstX0, coreStartX)) : 0;
		const int fy = (dstY0 > 0 && coreStartY > 0) ? std::min(featherY, std::min(dstY0, coreStartY)) : 0;
		if (fx > 0) {
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = 0; oy < outTileH; ++oy) {
				const int sy = clampCoord(coreStartY + oy, outH);
				const int outRow = sy * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				for (int ox = -fx; ox < 0; ++ox) {
					const int sx = clampCoord(coreStartX + ox, outW);
					const int idx = outRow + sx;
					const float w = static_cast<float>(ox + fx + 1) / denomX;
					dstRow[dstX0 + ox] = blendArgb(
						dstRow[dstX0 + ox],
						halfToByte(planeR[idx]),
						halfToByte(planeG[idx]),
						halfToByte(planeB[idx]),
						w
					);
				}
			}
		}
		if (fy > 0) {
			const float denomY = static_cast<float>(fy + 1);
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = -fy; oy < 0; ++oy) {
				const int sy = clampCoord(coreStartY + oy, outH);
				const int outRow = sy * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				const float wy = static_cast<float>(oy + fy + 1) / denomY;
				for (int ox = -fx; ox < outTileW; ++ox) {
					const int sx = clampCoord(coreStartX + ox, outW);
					const int idx = outRow + sx;
					const float wx = (ox < 0 && fx > 0) ? (static_cast<float>(ox + fx + 1) / denomX) : 1.0f;
					dstRow[dstX0 + ox] = blendArgb(
						dstRow[dstX0 + ox],
						halfToByte(planeR[idx]),
						halfToByte(planeG[idx]),
						halfToByte(planeB[idx]),
						wy * wx
					);
				}
			}
		}
	} else if (modelScale == 4) {
		for (int oy = 0; oy < outTileH; ++oy) {
			const int sy0 = clampCoord(coreStartY + oy * 2, outH);
			const int sy1 = clampCoord(sy0 + 1, outH);
			const int row0 = sy0 * outW;
			const int row1 = sy1 * outW;
			jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW + dstX0;
			for (int ox = 0; ox < outTileW; ++ox) {
				const int sx0 = clampCoord(coreStartX + ox * 2, outW);
				const int sx1 = clampCoord(sx0 + 1, outW);
				const int i00 = row0 + sx0;
				const int i01 = row0 + sx1;
				const int i10 = row1 + sx0;
				const int i11 = row1 + sx1;
				const float rAvg = (halfBitsToFloat(planeR[i00]) + halfBitsToFloat(planeR[i01]) + halfBitsToFloat(planeR[i10]) + halfBitsToFloat(planeR[i11])) * 0.25f;
				const float gAvg = (halfBitsToFloat(planeG[i00]) + halfBitsToFloat(planeG[i01]) + halfBitsToFloat(planeG[i10]) + halfBitsToFloat(planeG[i11])) * 0.25f;
				const float bAvg = (halfBitsToFloat(planeB[i00]) + halfBitsToFloat(planeB[i01]) + halfBitsToFloat(planeB[i10]) + halfBitsToFloat(planeB[i11])) * 0.25f;
				dstRow[ox] = static_cast<jint>(
					kAlphaMask |
					(static_cast<uint32_t>(floatToByte(rAvg)) << 16) |
					(static_cast<uint32_t>(floatToByte(gAvg)) << 8) |
					static_cast<uint32_t>(floatToByte(bAvg))
				);
			}
		}

		const int fx = (dstX0 > 0 && coreStartX >= 2) ? std::min(featherX, std::min(dstX0, coreStartX / 2)) : 0;
		const int fy = (dstY0 > 0 && coreStartY >= 2) ? std::min(featherY, std::min(dstY0, coreStartY / 2)) : 0;
		if (fx > 0) {
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = 0; oy < outTileH; ++oy) {
				const int sy0 = clampCoord(coreStartY + oy * 2, outH);
				const int sy1 = clampCoord(sy0 + 1, outH);
				const int row0 = sy0 * outW;
				const int row1 = sy1 * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				for (int ox = -fx; ox < 0; ++ox) {
					const int sx0 = clampCoord(coreStartX + ox * 2, outW);
					const int sx1 = clampCoord(sx0 + 1, outW);
					const int i00 = row0 + sx0;
					const int i01 = row0 + sx1;
					const int i10 = row1 + sx0;
					const int i11 = row1 + sx1;
					const uint8_t r = floatToByte((halfBitsToFloat(planeR[i00]) + halfBitsToFloat(planeR[i01]) + halfBitsToFloat(planeR[i10]) + halfBitsToFloat(planeR[i11])) * 0.25f);
					const uint8_t g = floatToByte((halfBitsToFloat(planeG[i00]) + halfBitsToFloat(planeG[i01]) + halfBitsToFloat(planeG[i10]) + halfBitsToFloat(planeG[i11])) * 0.25f);
					const uint8_t b = floatToByte((halfBitsToFloat(planeB[i00]) + halfBitsToFloat(planeB[i01]) + halfBitsToFloat(planeB[i10]) + halfBitsToFloat(planeB[i11])) * 0.25f);
					const float w = static_cast<float>(ox + fx + 1) / denomX;
					dstRow[dstX0 + ox] = blendArgb(dstRow[dstX0 + ox], r, g, b, w);
				}
			}
		}
		if (fy > 0) {
			const float denomY = static_cast<float>(fy + 1);
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = -fy; oy < 0; ++oy) {
				const int sy0 = clampCoord(coreStartY + oy * 2, outH);
				const int sy1 = clampCoord(sy0 + 1, outH);
				const int row0 = sy0 * outW;
				const int row1 = sy1 * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				const float wy = static_cast<float>(oy + fy + 1) / denomY;
				for (int ox = -fx; ox < outTileW; ++ox) {
					const int sx0 = clampCoord(coreStartX + ox * 2, outW);
					const int sx1 = clampCoord(sx0 + 1, outW);
					const int i00 = row0 + sx0;
					const int i01 = row0 + sx1;
					const int i10 = row1 + sx0;
					const int i11 = row1 + sx1;
					const uint8_t r = floatToByte((halfBitsToFloat(planeR[i00]) + halfBitsToFloat(planeR[i01]) + halfBitsToFloat(planeR[i10]) + halfBitsToFloat(planeR[i11])) * 0.25f);
					const uint8_t g = floatToByte((halfBitsToFloat(planeG[i00]) + halfBitsToFloat(planeG[i01]) + halfBitsToFloat(planeG[i10]) + halfBitsToFloat(planeG[i11])) * 0.25f);
					const uint8_t b = floatToByte((halfBitsToFloat(planeB[i00]) + halfBitsToFloat(planeB[i01]) + halfBitsToFloat(planeB[i10]) + halfBitsToFloat(planeB[i11])) * 0.25f);
					const float wx = (ox < 0 && fx > 0) ? (static_cast<float>(ox + fx + 1) / denomX) : 1.0f;
					dstRow[dstX0 + ox] = blendArgb(dstRow[dstX0 + ox], r, g, b, wy * wx);
				}
			}
		}
	} else {
		for (int oy = 0; oy < outTileH; ++oy) {
			const int sy = clampCoord(coreStartY + oy / targetScale, outH);
			const int outRow = sy * outW;
			jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW + dstX0;
			for (int ox = 0; ox < outTileW; ++ox) {
				const int sx = clampCoord(coreStartX + ox / targetScale, outW);
				const int idx = outRow + sx;
				dstRow[ox] = static_cast<jint>(
					kAlphaMask |
					(static_cast<uint32_t>(halfToByte(planeR[idx])) << 16) |
					(static_cast<uint32_t>(halfToByte(planeG[idx])) << 8) |
					static_cast<uint32_t>(halfToByte(planeB[idx]))
				);
			}
		}
	}
}

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_org_koitharu_kotatsu_reader_domain_NativeTileOps_nativePackArgbToNchwFloat(
	JNIEnv* env,
	jobject,
	jintArray srcPixelsArr,
	jint srcW,
	jint srcH,
	jint x0,
	jint y0,
	jint pad,
	jint tileSize,
	jobject outDirectFloatByteBuffer
) {
	if (!srcPixelsArr || !outDirectFloatByteBuffer || srcW <= 0 || srcH <= 0 || tileSize <= 0) return;
	auto* outBytes = static_cast<uint8_t*>(env->GetDirectBufferAddress(outDirectFloatByteBuffer));
	if (!outBytes) return;
	auto* outFloats = reinterpret_cast<float*>(outBytes);

	jint* src = static_cast<jint*>(env->GetPrimitiveArrayCritical(srcPixelsArr, nullptr));
	if (!src) return;

	constexpr float kInv255 = 1.0f / 255.0f;
	const int planeSize = tileSize * tileSize;
	float* outR = outFloats;
	float* outG = outFloats + planeSize;
	float* outB = outFloats + planeSize * 2;

	int idx = 0;
	for (int py = 0; py < tileSize; ++py) {
		const int sy = reflectCoord(y0 - pad + py, srcH);
		const jint* row = src + static_cast<size_t>(sy) * srcW;

		const int startX = x0 - pad;
		const int endX = startX + tileSize;
		if (startX >= 0 && endX <= srcW) {
			const jint* span = row + startX;
			int px = 0;
#if NEMURI_HAS_NEON
			const float32x4_t inv = vdupq_n_f32(kInv255);
			const uint32x4_t maskFF = vdupq_n_u32(0xFFu);
			for (; px + 4 <= tileSize; px += 4) {
				const uint32x4_t p = vld1q_u32(reinterpret_cast<const uint32_t*>(span + px));
				const uint32x4_t r = vandq_u32(vshrq_n_u32(p, 16), maskFF);
				const uint32x4_t g = vandq_u32(vshrq_n_u32(p, 8), maskFF);
				const uint32x4_t b = vandq_u32(p, maskFF);
				vst1q_f32(outR + idx + px, vmulq_f32(vcvtq_f32_u32(r), inv));
				vst1q_f32(outG + idx + px, vmulq_f32(vcvtq_f32_u32(g), inv));
				vst1q_f32(outB + idx + px, vmulq_f32(vcvtq_f32_u32(b), inv));
			}
#endif
			for (; px < tileSize; ++px) {
				const uint32_t pixel = static_cast<uint32_t>(span[px]);
				outR[idx + px] = static_cast<float>((pixel >> 16) & 0xFFu) * kInv255;
				outG[idx + px] = static_cast<float>((pixel >> 8) & 0xFFu) * kInv255;
				outB[idx + px] = static_cast<float>(pixel & 0xFFu) * kInv255;
			}
			idx += tileSize;
		} else {
			for (int px = 0; px < tileSize; ++px) {
				const int sx = reflectCoord(startX + px, srcW);
				const uint32_t pixel = static_cast<uint32_t>(row[sx]);
				outR[idx] = static_cast<float>((pixel >> 16) & 0xFFu) * kInv255;
				outG[idx] = static_cast<float>((pixel >> 8) & 0xFFu) * kInv255;
				outB[idx] = static_cast<float>(pixel & 0xFFu) * kInv255;
				++idx;
			}
		}
	}

	env->ReleasePrimitiveArrayCritical(srcPixelsArr, src, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_org_koitharu_kotatsu_reader_domain_NativeTileOps_nativeUnpackNchwDirectFloatToArgb(
	JNIEnv* env,
	jobject,
	jobject outDirectFloatBuffer,
	jint outW,
	jint outH,
	jint outPlane,
	jint modelScale,
	jint coreStartX,
	jint coreStartY,
	jint cw,
	jint ch,
	jint dstX0,
	jint dstY0,
	jint dstW,
	jint dstH,
	jint targetScale,
	jint featherX,
	jint featherY,
	jintArray dstPixelsArr
) {
	if (!outDirectFloatBuffer || !dstPixelsArr || outW <= 0 || outH <= 0 || cw <= 0 || ch <= 0) return;
	auto* outFloat = static_cast<const float*>(env->GetDirectBufferAddress(outDirectFloatBuffer));
	if (!outFloat) return;
	auto* dstPixels = static_cast<jint*>(env->GetPrimitiveArrayCritical(dstPixelsArr, nullptr));
	if (!dstPixels) return;

	unpackNchwCoreToArgb(
		outFloat, outW, outH, outPlane, modelScale,
		coreStartX, coreStartY, cw, ch,
		dstX0, dstY0, dstW, dstH, targetScale,
		featherX, featherY, dstPixels
	);

	env->ReleasePrimitiveArrayCritical(dstPixelsArr, dstPixels, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_org_koitharu_kotatsu_reader_domain_NativeTileOps_nativeUnpackNchwFloatToArgb(
	JNIEnv* env,
	jobject,
	jfloatArray outFloatArr,
	jint outW,
	jint outH,
	jint outPlane,
	jint modelScale,
	jint coreStartX,
	jint coreStartY,
	jint cw,
	jint ch,
	jint dstX0,
	jint dstY0,
	jint dstW,
	jint dstH,
	jint targetScale,
	jint featherX,
	jint featherY,
	jintArray dstPixelsArr
) {
	if (!outFloatArr || !dstPixelsArr || outW <= 0 || outH <= 0 || cw <= 0 || ch <= 0) return;
	auto* outFloat = static_cast<jfloat*>(env->GetPrimitiveArrayCritical(outFloatArr, nullptr));
	if (!outFloat) return;
	auto* dstPixels = static_cast<jint*>(env->GetPrimitiveArrayCritical(dstPixelsArr, nullptr));
	if (!dstPixels) {
		env->ReleasePrimitiveArrayCritical(outFloatArr, outFloat, JNI_ABORT);
		return;
	}

	unpackNchwCoreToArgb(
		outFloat, outW, outH, outPlane, modelScale,
		coreStartX, coreStartY, cw, ch,
		dstX0, dstY0, dstW, dstH, targetScale,
		featherX, featherY, dstPixels
	);

	env->ReleasePrimitiveArrayCritical(dstPixelsArr, dstPixels, 0);
	env->ReleasePrimitiveArrayCritical(outFloatArr, outFloat, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_org_koitharu_kotatsu_reader_domain_NativeTileOps_nativeUnpackNhwcFloatToArgb(
	JNIEnv* env,
	jobject,
	jfloatArray outFloatArr,
	jint outW,
	jint outH,
	jint modelScale,
	jint coreStartX,
	jint coreStartY,
	jint cw,
	jint ch,
	jint dstX0,
	jint dstY0,
	jint dstW,
	jint dstH,
	jint targetScale,
	jint featherX,
	jint featherY,
	jintArray dstPixelsArr
) {
	if (!outFloatArr || !dstPixelsArr || outW <= 0 || outH <= 0 || cw <= 0 || ch <= 0) return;
	auto* outFloat = static_cast<jfloat*>(env->GetPrimitiveArrayCritical(outFloatArr, nullptr));
	if (!outFloat) return;
	auto* dstPixels = static_cast<jint*>(env->GetPrimitiveArrayCritical(dstPixelsArr, nullptr));
	if (!dstPixels) {
		env->ReleasePrimitiveArrayCritical(outFloatArr, outFloat, JNI_ABORT);
		return;
	}

	const int outTileW = std::min(cw * targetScale, dstW - dstX0);
	const int outTileH = std::min(ch * targetScale, dstH - dstY0);
	constexpr uint32_t kAlphaMask = 0xFF000000u;

	if (modelScale == 4) {
		for (int oy = 0; oy < outTileH; ++oy) {
			const int sy0 = clampCoord(coreStartY + oy * 2, outH);
			const int sy1 = clampCoord(sy0 + 1, outH);
			const int row0 = sy0 * outW;
			const int row1 = sy1 * outW;
			jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW + dstX0;
			for (int ox = 0; ox < outTileW; ++ox) {
				const int sx0 = clampCoord(coreStartX + ox * 2, outW);
				const int sx1 = clampCoord(sx0 + 1, outW);
				const int b00 = (row0 + sx0) * 3;
				const int b01 = (row0 + sx1) * 3;
				const int b10 = (row1 + sx0) * 3;
				const int b11 = (row1 + sx1) * 3;
				const float rAvg = (outFloat[b00] + outFloat[b01] + outFloat[b10] + outFloat[b11]) * 0.25f;
				const float gAvg = (outFloat[b00 + 1] + outFloat[b01 + 1] + outFloat[b10 + 1] + outFloat[b11 + 1]) * 0.25f;
				const float bAvg = (outFloat[b00 + 2] + outFloat[b01 + 2] + outFloat[b10 + 2] + outFloat[b11 + 2]) * 0.25f;
				dstRow[ox] = static_cast<jint>(
					kAlphaMask |
					(static_cast<uint32_t>(floatToByte(rAvg)) << 16) |
					(static_cast<uint32_t>(floatToByte(gAvg)) << 8) |
					static_cast<uint32_t>(floatToByte(bAvg))
				);
			}
		}

		const int fx = (dstX0 > 0 && coreStartX >= 2) ? std::min(featherX, std::min(dstX0, coreStartX / 2)) : 0;
		const int fy = (dstY0 > 0 && coreStartY >= 2) ? std::min(featherY, std::min(dstY0, coreStartY / 2)) : 0;
		if (fx > 0) {
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = 0; oy < outTileH; ++oy) {
				const int sy0 = clampCoord(coreStartY + oy * 2, outH);
				const int sy1 = clampCoord(sy0 + 1, outH);
				const int row0 = sy0 * outW;
				const int row1 = sy1 * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				for (int ox = -fx; ox < 0; ++ox) {
					const int sx0 = clampCoord(coreStartX + ox * 2, outW);
					const int sx1 = clampCoord(sx0 + 1, outW);
					const int b00 = (row0 + sx0) * 3;
					const int b01 = (row0 + sx1) * 3;
					const int b10 = (row1 + sx0) * 3;
					const int b11 = (row1 + sx1) * 3;
					const uint8_t r = floatToByte((outFloat[b00] + outFloat[b01] + outFloat[b10] + outFloat[b11]) * 0.25f);
					const uint8_t g = floatToByte((outFloat[b00 + 1] + outFloat[b01 + 1] + outFloat[b10 + 1] + outFloat[b11 + 1]) * 0.25f);
					const uint8_t b = floatToByte((outFloat[b00 + 2] + outFloat[b01 + 2] + outFloat[b10 + 2] + outFloat[b11 + 2]) * 0.25f);
					const float w = static_cast<float>(ox + fx + 1) / denomX;
					dstRow[dstX0 + ox] = blendArgb(dstRow[dstX0 + ox], r, g, b, w);
				}
			}
		}
		if (fy > 0) {
			const float denomY = static_cast<float>(fy + 1);
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = -fy; oy < 0; ++oy) {
				const int sy0 = clampCoord(coreStartY + oy * 2, outH);
				const int sy1 = clampCoord(sy0 + 1, outH);
				const int row0 = sy0 * outW;
				const int row1 = sy1 * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				const float wy = static_cast<float>(oy + fy + 1) / denomY;
				for (int ox = -fx; ox < outTileW; ++ox) {
					const int sx0 = clampCoord(coreStartX + ox * 2, outW);
					const int sx1 = clampCoord(sx0 + 1, outW);
					const int b00 = (row0 + sx0) * 3;
					const int b01 = (row0 + sx1) * 3;
					const int b10 = (row1 + sx0) * 3;
					const int b11 = (row1 + sx1) * 3;
					const uint8_t r = floatToByte((outFloat[b00] + outFloat[b01] + outFloat[b10] + outFloat[b11]) * 0.25f);
					const uint8_t g = floatToByte((outFloat[b00 + 1] + outFloat[b01 + 1] + outFloat[b10 + 1] + outFloat[b11 + 1]) * 0.25f);
					const uint8_t b = floatToByte((outFloat[b00 + 2] + outFloat[b01 + 2] + outFloat[b10 + 2] + outFloat[b11 + 2]) * 0.25f);
					const float wx = (ox < 0 && fx > 0) ? (static_cast<float>(ox + fx + 1) / denomX) : 1.0f;
					dstRow[dstX0 + ox] = blendArgb(dstRow[dstX0 + ox], r, g, b, wy * wx);
				}
			}
		}
	} else {
		for (int oy = 0; oy < outTileH; ++oy) {
			const int sy = clampCoord(coreStartY + oy, outH);
			const int rowOff = sy * outW;
			jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW + dstX0;
			for (int ox = 0; ox < outTileW; ++ox) {
				const int sx = clampCoord(coreStartX + ox, outW);
				const int base = (rowOff + sx) * 3;
				dstRow[ox] = static_cast<jint>(
					kAlphaMask |
					(static_cast<uint32_t>(floatToByte(outFloat[base])) << 16) |
					(static_cast<uint32_t>(floatToByte(outFloat[base + 1])) << 8) |
					static_cast<uint32_t>(floatToByte(outFloat[base + 2]))
				);
			}
		}

		const int fx = (dstX0 > 0 && coreStartX > 0) ? std::min(featherX, std::min(dstX0, coreStartX)) : 0;
		const int fy = (dstY0 > 0 && coreStartY > 0) ? std::min(featherY, std::min(dstY0, coreStartY)) : 0;
		if (fx > 0) {
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = 0; oy < outTileH; ++oy) {
				const int sy = clampCoord(coreStartY + oy, outH);
				const int rowOff = sy * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				for (int ox = -fx; ox < 0; ++ox) {
					const int sx = clampCoord(coreStartX + ox, outW);
					const int base = (rowOff + sx) * 3;
					const float w = static_cast<float>(ox + fx + 1) / denomX;
					dstRow[dstX0 + ox] = blendArgb(
						dstRow[dstX0 + ox],
						floatToByte(outFloat[base]),
						floatToByte(outFloat[base + 1]),
						floatToByte(outFloat[base + 2]),
						w
					);
				}
			}
		}
		if (fy > 0) {
			const float denomY = static_cast<float>(fy + 1);
			const float denomX = static_cast<float>(fx + 1);
			for (int oy = -fy; oy < 0; ++oy) {
				const int sy = clampCoord(coreStartY + oy, outH);
				const int rowOff = sy * outW;
				jint* dstRow = dstPixels + static_cast<size_t>(dstY0 + oy) * dstW;
				const float wy = static_cast<float>(oy + fy + 1) / denomY;
				for (int ox = -fx; ox < outTileW; ++ox) {
					const int sx = clampCoord(coreStartX + ox, outW);
					const int base = (rowOff + sx) * 3;
					const float wx = (ox < 0 && fx > 0) ? (static_cast<float>(ox + fx + 1) / denomX) : 1.0f;
					dstRow[dstX0 + ox] = blendArgb(
						dstRow[dstX0 + ox],
						floatToByte(outFloat[base]),
						floatToByte(outFloat[base + 1]),
						floatToByte(outFloat[base + 2]),
						wy * wx
					);
				}
			}
		}
	}

	env->ReleasePrimitiveArrayCritical(dstPixelsArr, dstPixels, 0);
	env->ReleasePrimitiveArrayCritical(outFloatArr, outFloat, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_org_koitharu_kotatsu_reader_domain_NativeTileOps_nativePackArgbToNchwHalf(
	JNIEnv* env,
	jobject,
	jintArray srcPixelsArr,
	jint srcW,
	jint srcH,
	jint x0,
	jint y0,
	jint pad,
	jint tileSize,
	jobject outDirectHalfByteBuffer
) {
	if (!srcPixelsArr || !outDirectHalfByteBuffer || srcW <= 0 || srcH <= 0 || tileSize <= 0) return;
	auto* outBytes = static_cast<uint8_t*>(env->GetDirectBufferAddress(outDirectHalfByteBuffer));
	if (!outBytes) return;
	auto* outHalves = reinterpret_cast<uint16_t*>(outBytes);

	jint* src = static_cast<jint*>(env->GetPrimitiveArrayCritical(srcPixelsArr, nullptr));
	if (!src) return;

	const uint16_t* lut = getByteToHalfLut();
	const int planeSize = tileSize * tileSize;
	uint16_t* outR = outHalves;
	uint16_t* outG = outHalves + planeSize;
	uint16_t* outB = outHalves + planeSize * 2;

	int idx = 0;
	for (int py = 0; py < tileSize; ++py) {
		const int sy = reflectCoord(y0 - pad + py, srcH);
		const jint* row = src + static_cast<size_t>(sy) * srcW;
		const int startX = x0 - pad;
		const int endX = startX + tileSize;
		if (startX >= 0 && endX <= srcW) {
			const jint* span = row + startX;
			for (int px = 0; px < tileSize; ++px) {
				const uint32_t pixel = static_cast<uint32_t>(span[px]);
				outR[idx + px] = lut[(pixel >> 16) & 0xFFu];
				outG[idx + px] = lut[(pixel >> 8) & 0xFFu];
				outB[idx + px] = lut[pixel & 0xFFu];
			}
			idx += tileSize;
		} else {
			for (int px = 0; px < tileSize; ++px) {
				const int sx = reflectCoord(startX + px, srcW);
				const uint32_t pixel = static_cast<uint32_t>(row[sx]);
				outR[idx] = lut[(pixel >> 16) & 0xFFu];
				outG[idx] = lut[(pixel >> 8) & 0xFFu];
				outB[idx] = lut[pixel & 0xFFu];
				++idx;
			}
		}
	}

	env->ReleasePrimitiveArrayCritical(srcPixelsArr, src, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_org_koitharu_kotatsu_reader_domain_NativeTileOps_nativeUnpackNchwDirectHalfToArgb(
	JNIEnv* env,
	jobject,
	jobject outDirectShortBuffer,
	jint outW,
	jint outH,
	jint outPlane,
	jint modelScale,
	jint coreStartX,
	jint coreStartY,
	jint cw,
	jint ch,
	jint dstX0,
	jint dstY0,
	jint dstW,
	jint dstH,
	jint targetScale,
	jint featherX,
	jint featherY,
	jintArray dstPixelsArr
) {
	if (!outDirectShortBuffer || !dstPixelsArr || outW <= 0 || outH <= 0 || cw <= 0 || ch <= 0) return;
	auto* outHalf = static_cast<const uint16_t*>(env->GetDirectBufferAddress(outDirectShortBuffer));
	if (!outHalf) return;
	auto* dstPixels = static_cast<jint*>(env->GetPrimitiveArrayCritical(dstPixelsArr, nullptr));
	if (!dstPixels) return;

	unpackNchwHalfCoreToArgb(
		outHalf, outW, outH, outPlane, modelScale,
		coreStartX, coreStartY, cw, ch,
		dstX0, dstY0, dstW, dstH, targetScale,
		featherX, featherY, dstPixels
	);

	env->ReleasePrimitiveArrayCritical(dstPixelsArr, dstPixels, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_org_koitharu_kotatsu_reader_domain_NativeTileOps_nativeUnpackNchwHalfToArgb(
	JNIEnv* env,
	jobject,
	jshortArray outHalfArr,
	jint outW,
	jint outH,
	jint outPlane,
	jint modelScale,
	jint coreStartX,
	jint coreStartY,
	jint cw,
	jint ch,
	jint dstX0,
	jint dstY0,
	jint dstW,
	jint dstH,
	jint targetScale,
	jint featherX,
	jint featherY,
	jintArray dstPixelsArr
) {
	if (!outHalfArr || !dstPixelsArr || outW <= 0 || outH <= 0 || cw <= 0 || ch <= 0) return;
	auto* outHalf = static_cast<jshort*>(env->GetPrimitiveArrayCritical(outHalfArr, nullptr));
	if (!outHalf) return;
	auto* dstPixels = static_cast<jint*>(env->GetPrimitiveArrayCritical(dstPixelsArr, nullptr));
	if (!dstPixels) {
		env->ReleasePrimitiveArrayCritical(outHalfArr, outHalf, JNI_ABORT);
		return;
	}

	unpackNchwHalfCoreToArgb(
		reinterpret_cast<const uint16_t*>(outHalf), outW, outH, outPlane, modelScale,
		coreStartX, coreStartY, cw, ch,
		dstX0, dstY0, dstW, dstH, targetScale,
		featherX, featherY, dstPixels
	);

	env->ReleasePrimitiveArrayCritical(dstPixelsArr, dstPixels, 0);
	env->ReleasePrimitiveArrayCritical(outHalfArr, outHalf, JNI_ABORT);
}
