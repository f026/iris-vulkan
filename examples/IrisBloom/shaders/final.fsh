#version 460 core
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(location = 0) out vec4 color;

void main() {
    vec4 scene = texelFetch(colortex0, ivec2(gl_FragCoord.xy), 0);
    float luma = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));
    color = vec4(clamp(mix(vec3(luma), scene.rgb, 1.08), 0.0, 1.0), scene.a);
}
