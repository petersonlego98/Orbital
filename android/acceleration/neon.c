#include <jni.h>
#include <arm_neon.h>
#include <math.h>

JNIEXPORT jboolean JNICALL Java_orbital_engine_simd_AndroidNeon_step(
    JNIEnv *env, jclass cls, jobject buffer, jint stride, jint from, jint count, jfloat dt, jboolean zero){
    (void)cls;
    if(!buffer || stride < 1 || from < 0 || count < 0 || from > stride - count ||
       (*env)->GetDirectBufferCapacity(env, buffer) < (jlong)stride * 20) return JNI_FALSE;
    float *x = (*env)->GetDirectBufferAddress(env, buffer);
    if(!x) return JNI_FALSE;
    float *y = x + stride, *vx = y + stride, *vy = vx + stride, *drag = vy + stride;
    int end = from + count, i = from;
    float32x4_t z = vdupq_n_f32(0), one = vdupq_n_f32(1), eps = vdupq_n_f32(1e-6f);
    for(; i <= end - 4; i += 4){
        float32x4_t px = vld1q_f32(x+i), py = vld1q_f32(y+i);
        float32x4_t sx = vld1q_f32(vx+i), sy = vld1q_f32(vy+i);
        float32x4_t nx = vaddq_f32(px, vmulq_n_f32(sx, dt));
        float32x4_t ny = vaddq_f32(py, vmulq_n_f32(sy, dt));
        if(zero){
            sx = vbslq_f32(vcleq_f32(vabdq_f32(px,nx), eps), z, sx);
            sy = vbslq_f32(vcleq_f32(vabdq_f32(py,ny), eps), z, sy);
        }
        float32x4_t scale = vmaxq_f32(z, vsubq_f32(one, vmulq_n_f32(vld1q_f32(drag+i), dt)));
        vst1q_f32(x+i,nx);
        vst1q_f32(y+i,ny);
        vst1q_f32(vx+i,vmulq_f32(sx,scale));
        vst1q_f32(vy+i,vmulq_f32(sy,scale));
    }
    for(; i < end; i++){
        float px = x[i], py = y[i], scale = 1.f - drag[i]*dt;
        if(scale < 0) scale = 0;
        x[i] += vx[i]*dt;
        y[i] += vy[i]*dt;
        vx[i] = (zero && fabsf(px-x[i]) <= 1e-6f ? 0.f : vx[i])*scale;
        vy[i] = (zero && fabsf(py-y[i]) <= 1e-6f ? 0.f : vy[i])*scale;
    }
    return JNI_TRUE;
}
