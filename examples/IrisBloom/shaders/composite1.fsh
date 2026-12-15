#version 460 core
/* RENDERTARGETS: 0 */
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(std140, set = 0, binding = 1) uniform IrisFrame { vec4 irisView; };
layout(set = 0, binding = 2) uniform sampler2D colortex1;
layout(location = 0) out vec4 color;

void main() {
    vec2 uv = gl_FragCoord.xy * irisView.zw;
    vec2 dy = vec2(0.0, 1.2 / float(textureSize(colortex1, 0).y));
    vec3 glow = texture(colortex1, uv).rgb * 0.375;
    glow += (texture(colortex1, uv - dy).rgb + texture(colortex1, uv + dy).rgb) * 0.3125;
    vec4 scene = texelFetch(colortex0, ivec2(gl_FragCoord.xy), 0);
    color = vec4(scene.rgb + 0.44 * glow * (1.0 - scene.rgb), scene.a);
}
