#version 460 core
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(set = 0, binding = 1) uniform sampler2D depthtex0;
layout(std140, set = 0, binding = 2) uniform IrisWorld {
    mat4 irisViewRotation;
    vec4 irisCameraTime;
    vec4 irisCameraLowTick;
    vec4 irisSun;
    vec4 irisMoon;
    vec4 irisWeather;
};
layout(std140, set = 0, binding = 4) uniform IrisHandLight {
    vec4 leftLight;
    vec4 rightLight;
};
layout(std140, set = 0, binding = 5) uniform IrisFrame { vec4 irisView; };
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

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 scene = texelFetch(colortex0, pixel, 0);
    float z = texelFetch(depthtex0, pixel, 0).r;
    vec4 h = basePosition + depthAxis * z;
    vec3 pos = h.xyz / max(h.w, 1e-5);
    color = scene;
    // The branch depends only on uniform values, so derivatives stay coherent.
    if (leftLight.w > 0.0 || rightLight.w > 0.0) {
        vec3 dx = dFdx(pos);
        vec3 dy = dFdy(pos);
        if (z <= 0.0 || h.w <= 0.0) return;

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
    }
    if (z <= 0.0 || h.w <= 0.0 || irisSun.w == 0.0) return;
    vec3 relative = transpose(mat3(irisViewRotation)) * pos;
    float altitude = irisCameraTime.y + (irisCameraLowTick.y + relative.y);
    float day = smoothstep(-0.15, 0.25, irisSun.y);
    float fog = smoothstep(5.0, clamp(irisWeather.z, 32.0, 160.0), length(relative));
    fog *= mix(0.42, 0.85, irisWeather.x) * (1.0 - 0.7 * smoothstep(64.0, 165.0, altitude));
    vec3 haze = mix(vec3(0.07, 0.10, 0.19), vec3(0.78, 0.87, 0.97), day);
    color.rgb = mix(color.rgb, haze * (1.0 - 0.55 * irisWeather.y), fog);
    vec2 uv = gl_FragCoord.xy * irisView.zw;
    vec2 offset = uv - 0.5;
    color.rgb *= 1.0 - 0.10 * dot(offset, offset);
}
