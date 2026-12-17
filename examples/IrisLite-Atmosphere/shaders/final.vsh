#version 460 core
layout(std140, set = 0, binding = 3) uniform Projection { mat4 ProjMat; };
layout(location = 0) out vec4 basePosition;
layout(location = 1) flat out vec4 depthAxis;

void main() {
    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(2.0 * p - 1.0, 0.5, 1.0);
    // Invert at the three vertices. Reconstruct homogeneous position with one MAD per pixel.
    mat4 inv = inverse(ProjMat);
    basePosition = inv * vec4(gl_Position.xy, 0.0, 1.0);
    depthAxis = inv[2];
}
