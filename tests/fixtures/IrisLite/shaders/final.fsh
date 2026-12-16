#version 460 core
#include "/lib/dusk.glsl"
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(set = 0, binding = 1) uniform sampler2D depthtex0;
layout(std140, set = 0, binding = 2) uniform IrisHandLight {
    vec4 leftLight;
    vec4 rightLight;
};
layout(location = 0) in vec4 basePosition;
layout(location = 1) flat in vec4 depthAxis;
layout(location = 0) out vec4 color;

vec3 lightAt(vec3 pos, vec3 normal, float side, vec4 light) {
    vec3 delta = vec3(side, -0.26, -0.42) - pos;
    float d2 = dot(delta, delta);
    float a = max(1.0 - d2 * light.w, 0.0);
    float cosine = clamp(dot(normal, delta) * inversesqrt(max(d2, 1e-6)), 0.0, 1.0);
    float diffuse = mix(0.32, 1.0, cosine);
    vec3 tint = light.r > light.b ? vec3(1.4, 1.5, 0.48) : vec3(0.25, 1.15, 1.75);
    return light.rgb * tint * (diffuse * a * a / (1.0 + 0.075 * d2));
}

vec3 grade(vec3 rgb) {
    rgb = dusk(rgb);
    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    return clamp(mix(vec3(luma), rgb, 1.08), 0.0, 1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 scene = texelFetch(colortex0, pixel, 0);
    float z = texelFetch(depthtex0, pixel, 0).r;
    vec4 h = basePosition + depthAxis * z;
    vec3 pos = h.xyz / max(h.w, 1e-5);
    // Evaluate derivatives before any divergent exit, including at the skyline.
    vec3 dx = dFdx(pos);
    vec3 dy = dFdy(pos);
    color = scene;
    if (z <= 0.0 || h.w <= 0.0) {
        color.rgb = grade(color.rgb);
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

    vec3 light = lightAt(pos, n, -0.38, leftLight) + lightAt(pos, n, 0.38, rightLight);
    float luma = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));
    // Reduce the nighttime colour cast in the reflected light only.
    vec3 surface = mix(vec3(luma), scene.rgb, 0.55) / (0.055 + luma);
    color.rgb += (1.0 - scene.rgb) * surface * (light / (1.0 + light)) *
                 (1.0 - smoothstep(0.12, 0.75, luma));
    color.rgb = grade(color.rgb);
}
