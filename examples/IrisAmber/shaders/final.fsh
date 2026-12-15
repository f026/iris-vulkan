#version 120
uniform sampler2D colortex0;
uniform float viewWidth;
uniform float viewHeight;
uniform float aspectRatio;
varying vec2 texcoord;

void main() {
    vec4 scene = texture2D(colortex0, texcoord);
    vec2 p = (texcoord - 0.5) * vec2(aspectRatio, 1.0);
    float edge = 2.0 / viewHeight;
    float mask = 1.0 - smoothstep(0.35 - edge, 0.35 + edge, length(p));
    float luma = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 amber = clamp(vec3(1.20, 0.89, 0.55) * luma, 0.0, 1.0);
    float ring = 1.0 - smoothstep(0.0, max(edge, 2.0 / viewWidth), abs(length(p) - 0.35));
    vec3 color = mix(amber, scene.rgb, mask);
    gl_FragColor = vec4(mix(color, vec3(1.0, 0.79, 0.35), ring * 0.85), scene.a);
}
