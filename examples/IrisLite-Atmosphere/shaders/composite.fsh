#version 460 core
/* RENDERTARGETS: 1 */
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(std140, set = 0, binding = 1) uniform IrisFrame { vec4 irisView; };
layout(location = 0) out vec4 color;

vec3 bright(vec2 uv) {
    vec3 c = textureLod(colortex0, uv, 0.0).rgb;
    // Keep near-white light sources, but reject most diffuse sky and sand.
    float white = smoothstep(0.90, 1.0, min(c.r, min(c.g, c.b)));
    float fire = smoothstep(0.32, 0.63, c.r - c.b) * smoothstep(0.58, 0.91, c.r);
    // Prefer saturated orange over redstone and pale sunset colours.
    float ember = smoothstep(0.08, 0.30, c.g - c.b) * smoothstep(0.10, 0.36, c.r - c.g);
    return c * max(white * 0.85, fire) + vec3(0.30, 0.135, 0.018) * (fire * ember);
}

void main() {
    vec2 size = max(floor(irisView.xy * 0.5), vec2(1.0));
    vec2 uv = gl_FragCoord.xy / size;
    vec2 dx = vec2(1.0 / size.x, 0.0);
    // Threshold before filtering. The half-resolution grid samples 2x2 footprints.
    vec3 glow = bright(uv) * 0.13357122;
    glow += (bright(uv - 1.0 * dx) + bright(uv + 1.0 * dx)) * 0.12635296;
    glow += (bright(uv - 2.0 * dx) + bright(uv + 2.0 * dx)) * 0.10695547;
    glow += (bright(uv - 3.0 * dx) + bright(uv + 3.0 * dx)) * 0.08101504;
    glow += (bright(uv - 4.0 * dx) + bright(uv + 4.0 * dx)) * 0.05491277;
    glow += (bright(uv - 5.0 * dx) + bright(uv + 5.0 * dx)) * 0.03330628;
    glow += (bright(uv - 6.0 * dx) + bright(uv + 6.0 * dx)) * 0.01807690;
    glow += (bright(uv - 7.0 * dx) + bright(uv + 7.0 * dx)) * 0.00877944;
    glow += (bright(uv - 8.0 * dx) + bright(uv + 8.0 * dx)) * 0.00381553;
    color = vec4(glow, 1.0);
}
