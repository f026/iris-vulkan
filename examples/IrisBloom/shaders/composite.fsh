#version 460 core
/* RENDERTARGETS: 1 */
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(std140, set = 0, binding = 1) uniform IrisFrame { vec4 irisView; };
layout(location = 0) out vec4 color;

vec3 bright(vec2 uv) {
    vec3 c = texture(colortex0, uv).rgb;
    float peak = max(c.r, max(c.g, c.b));
    return c * smoothstep(0.65, 0.98, peak);
}

void main() {
    vec2 uv = gl_FragCoord.xy / max(floor(irisView.xy * 0.5), vec2(1.0));
    vec2 dx = vec2(2.0 * irisView.z, 0.0);
    vec3 glow = bright(uv) * 0.375;
    glow += (bright(uv - dx) + bright(uv + dx)) * 0.25;
    glow += (bright(uv - 2.0 * dx) + bright(uv + 2.0 * dx)) * 0.0625;
    color = vec4(glow, 1.0);
}
