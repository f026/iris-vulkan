#version 460 core
#include "/lib/dusk.glsl"
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(location = 0) out vec4 color;

vec3 grade(vec3 rgb) {
    rgb = dusk(rgb);
    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    return clamp(mix(vec3(luma), rgb, 1.08), 0.0, 1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 scene = texelFetch(colortex0, pixel, 0);
    color = vec4(grade(scene.rgb), scene.a);
}
