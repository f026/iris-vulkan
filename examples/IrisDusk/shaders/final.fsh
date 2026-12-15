#version 460 core
#include "/lib/dusk.glsl"

layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(location = 0) out vec4 color;

void main() {
    vec4 scene = texelFetch(colortex0, ivec2(gl_FragCoord.xy), 0);
    color = vec4(dusk(scene.rgb), scene.a);
}
