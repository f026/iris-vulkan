#version 460 core
#include "/lib/dusk.glsl"
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(set = 0, binding = 1) uniform sampler2D depthtex0;
layout(std140, set = 0, binding = 2) uniform IrisWorld {
    mat4 irisViewRotation;
    vec4 irisCameraTime;
    vec4 irisCameraLowTick;
    vec4 irisSun;
    vec4 irisMoon;
    vec4 irisWeather;
    vec4 irisLeftPosition;
    vec4 irisRightPosition;
    vec4 irisLeftEmission;
    vec4 irisRightEmission;
    vec4 irisFire[3];
};
layout(std140, set = 0, binding = 4) uniform IrisHandLight {
    vec4 leftLight;
    vec4 rightLight;
};
layout(location = 0) in vec4 basePosition;
layout(location = 1) flat in vec4 depthAxis;
layout(location = 0) out vec4 color;

// Set true and reload to isolate normal-dependent lighting at block edges.
const bool flatDiffuse = false;

vec3 lightAt(vec3 pos, vec3 normal, vec3 source, vec4 light) {
    vec3 delta = source - pos;
    float d2 = dot(delta, delta);
    float a = max(1.0 - d2 * light.w, 0.0);
    float cosine = clamp(dot(normal, delta) * inversesqrt(max(d2, 1e-6)), 0.0, 1.0);
    float diffuse = flatDiffuse ? 0.66 : mix(0.32, 1.0, cosine);
    vec3 tint = light.r > light.b ? vec3(1.4, 1.5, 0.48) : vec3(0.25, 1.15, 1.75);
    return light.rgb * tint * (diffuse * a * a / (1.0 + 0.075 * d2));
}

vec3 flame(vec3 pos, vec3 n, vec4 source) {
    return lightAt(pos, n, source.xyz, vec4(1.38, 0.54, 0.14, 1.0 / 49.0)) * source.w;
}

vec3 grade(vec3 rgb) {
    rgb = dusk(rgb);
    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    return clamp(mix(vec3(luma), rgb, 1.08), 0.0, 1.0);
}


// Only the world-space vertical component needs a change of basis.
vec3 atmosphere(vec3 rgb, vec3 pos) {
    float altitude = irisCameraTime.y + (irisCameraLowTick.y + dot(irisViewRotation[1].xyz, pos));
    float day = smoothstep(-0.15, 0.25, irisSun.y);
    float twilight = 1.0 - smoothstep(0.0, 0.22, abs(irisSun.y));
    float rain = clamp(irisWeather.x, 0.0, 1.0);
    float storm = clamp(irisWeather.y, 0.0, 1.0);
    float distanceFog = smoothstep(10.0, clamp(irisWeather.z, 48.0, 176.0), length(pos));
    float density = mix(0.30, 0.65, rain) * (1.0 - 0.65 * smoothstep(64.0, 165.0, altitude));
    vec3 haze = mix(vec3(0.045, 0.065, 0.125), vec3(0.74, 0.84, 0.96), day);
    haze = mix(haze, vec3(0.76, 0.40, 0.26), twilight * (1.0 - rain) * 0.48);
    return mix(rgb, haze * (1.0 - 0.45 * storm), density * distanceFog);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 scene = texelFetch(colortex0, pixel, 0);
    float z = texelFetch(depthtex0, pixel, 0).r;
    vec4 h = basePosition + depthAxis * z;
    vec3 pos = h.xyz / max(h.w, 1e-5);
    color = scene;
    // The branch depends only on uniform values, so derivatives stay coherent.
    bool avatar = irisLeftPosition.w > 0.0;
    vec4 left = avatar ? irisLeftEmission : leftLight;
    vec4 right = avatar ? irisRightEmission : rightLight;
    bool held = left.w > 0.0 || right.w > 0.0;
    if (held || irisFire[0].w > 0.0 || irisFire[1].w > 0.0) {
        vec3 dx = dFdx(pos);
        vec3 dy = dFdy(pos);
        if (z <= 0.0 || h.w <= 0.0) {
            color.rgb = grade(scene.rgb);
            return;
        }

        vec3 n = cross(dx, dy);
        float n2 = dot(n, n);
        n *= inversesqrt(max(n2, 1e-24));
        if (dot(n, pos) > 0.0) n = -n;
        // At depth jumps the quad can span unrelated faces. Fall back to a view-facing normal.
        float span2 = max(dot(dx, dx), dot(dy, dy));
        float distance2 = max(dot(pos, pos), 1e-6);
        if (span2 > 0.0004 * distance2 || n2 < 1e-24) n = -pos * inversesqrt(distance2);

        vec3 lpos = avatar ? irisLeftPosition.xyz : vec3(-0.38, -0.26, -0.42);
        vec3 rpos = avatar ? irisRightPosition.xyz : vec3(0.38, -0.26, -0.42);
        vec3 light = vec3(0.0);
        if (held) light = (lightAt(pos, n, lpos, left) + lightAt(pos, n, rpos, right)) * irisWeather.w;
        if (irisFire[0].w > 0.0) light += flame(pos, n, irisFire[0]);
        if (irisFire[1].w > 0.0) light += flame(pos, n, irisFire[1]);
        if (irisFire[2].w > 0.0) light += flame(pos, n, irisFire[2]);
        float luma = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));
        // Reduce the nighttime colour cast in the reflected light only.
        vec3 surface = mix(vec3(luma), scene.rgb, 0.55) / (0.055 + luma);
        color.rgb += (1.0 - scene.rgb) * surface * (light / (1.0 + light)) *
                     (1.0 - smoothstep(0.12, 0.75, luma));
    }
    color.rgb = grade(color.rgb);
    if (z > 0.0 && h.w > 0.0 && irisSun.w > 0.0) {
        color.rgb = atmosphere(color.rgb, pos);
    }
}
