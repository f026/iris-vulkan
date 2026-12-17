#version 460 core
/* RENDERTARGETS: 0 */
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(std140, set = 0, binding = 1) uniform IrisFrame { vec4 irisView; };
layout(set = 0, binding = 2) uniform sampler2D colortex1;
layout(location = 0) out vec4 color;

vec3 pairGlow(vec2 uv, vec2 offset) {
    return textureLod(colortex1, uv - offset, 0.0).rgb
         + textureLod(colortex1, uv + offset, 0.0).rgb;
}

void main() {
    vec2 uv = gl_FragCoord.xy * irisView.zw;
    vec2 dy = vec2(0.0, 1.0 / float(textureSize(colortex1, 0).y));
    // Linear sampling combines neighboring vertical weights.
    vec3 glow = textureLod(colortex1, uv, 0.0).rgb * 0.13357122;
    glow += pairGlow(uv, dy * 1.4584295) * 0.23330843;
    glow += pairGlow(uv, dy * 3.4039848) * 0.13592781;
    glow += pairGlow(uv, dy * 5.3518058) * 0.05138318;
    glow += pairGlow(uv, dy * 7.3029407) * 0.01259497;
    vec4 scene = texelFetch(colortex0, ivec2(gl_FragCoord.xy), 0);
    float peak = max(glow.r, max(glow.g, glow.b));
    float warm = smoothstep(0.01, 0.15, min(glow.r - glow.g, glow.g - glow.b));
    float gain = 1.85 + 0.95 * warm;
    vec3 halo = glow * (gain / (1.0 + gain * peak));
    color = vec4(scene.rgb + halo * (1.0 - scene.rgb), scene.a);
}
