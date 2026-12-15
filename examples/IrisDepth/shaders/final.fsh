#version 460 core
layout(set = 0, binding = 0) uniform sampler2D colortex0;
layout(set = 0, binding = 1) uniform sampler2D depthtex0;
layout(location = 0) out vec4 color;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 scene = texelFetch(colortex0, pixel, 0);
    float z = texelFetch(depthtex0, pixel, 0).r;
    // Expand small reverse-Z values for inspection. This is not linear distance.
    float shade = pow(clamp(z, 0.0, 1.0), 0.25);
    color = pixel.x < textureSize(colortex0, 0).x / 2 ? scene : vec4(vec3(shade), scene.a);
}
