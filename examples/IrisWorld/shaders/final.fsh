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
layout(location = 0) in vec4 basePosition;
layout(location = 1) flat in vec4 depthAxis;
layout(location = 0) out vec4 color;

float marker(vec3 ray, vec4 body, float radius) {
    float edge = abs(length(ray - body.xyz) - radius);
    return body.w * (1.0 - smoothstep(0.001, 0.003, edge));
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    color = texelFetch(colortex0, pixel, 0);
    float depth = texelFetch(depthtex0, pixel, 0).r;
    vec4 h = basePosition + depthAxis * depth;
    vec3 world = transpose(mat3(irisViewRotation)) * h.xyz;
    vec3 ray = normalize(world);
    if (depth <= 0.0) {
        color.rgb = mix(color.rgb, vec3(1.0, 0.62, 0.1), marker(ray, irisSun, 0.18));
        color.rgb = mix(color.rgb, vec3(0.35, 0.8, 1.0), marker(ray, irisMoon, 0.13));
    } else if (h.w > 0.0 && irisSun.w > 0.0) {
        vec3 relative = world / h.w;
        float altitude = irisCameraTime.y + (irisCameraLowTick.y + relative.y);
        float day = smoothstep(-0.15, 0.25, irisSun.y);
        float rain = irisWeather.x;
        float fog = smoothstep(5.0, max(32.0, min(160.0, irisWeather.z)), length(relative));
        fog *= mix(0.42, 0.85, rain) * (1.0 - 0.7 * smoothstep(64.0, 165.0, altitude));
        vec3 haze = mix(vec3(0.07, 0.10, 0.19), vec3(0.78, 0.87, 0.97), day);
        color.rgb = mix(color.rgb, haze * (1.0 - 0.55 * irisWeather.y), fog);
    }
    // Top strip: 24-hour clock (left to right from 0 ticks), rain and thunder.
    vec2 uv = gl_FragCoord.xy / vec2(textureSize(colortex0, 0));
    if (uv.y < 0.008) {
        float ticks = irisCameraTime.w / 24000.0;
        color.rgb = abs(uv.x - ticks) < 0.002 ? vec3(1.0) : vec3(0.08, 0.10, 0.15);
    } else if (uv.y < 0.014 && uv.x < irisWeather.x) color.rgb = vec3(0.2, 0.65, 1.0);
    else if (uv.y >= 0.014 && uv.y < 0.020 && uv.x < irisWeather.y) color.rgb = vec3(0.85, 0.45, 1.0);
}
