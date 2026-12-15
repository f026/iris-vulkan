#version 460 core
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(std140, set = 0, binding = 1) uniform IrisFrame { vec4 irisView; };
layout(location = 0) out vec4 color;

void main() {
    vec4 scene = texelFetch(colortex0, ivec2(gl_FragCoord.xy), 0);
    float luma = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));
    color = gl_FragCoord.x * irisView.z < 0.5 ? scene : vec4(vec3(luma), scene.a);
}
