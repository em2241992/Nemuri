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
	jint targetScale,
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

	const int outTileW = cw * targetScale;
	const int outTileH = ch * targetScale;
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
	}

	env->ReleasePrimitiveArrayCritical(dstPixelsArr, dstPixels, 0);
	env->ReleasePrimitiveArrayCritical(outFloatArr, outFloat, JNI_ABORT);
}
