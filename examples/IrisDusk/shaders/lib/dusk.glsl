const float duskStrength = 0.70;

vec3 dusk(vec3 rgb) {
    float light = clamp(dot(rgb, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
    vec3 tint = mix(vec3(0.48, 0.66, 1.0), vec3(1.0, 0.73, 0.45), light);
    return mix(rgb, tint * light, duskStrength);
}
