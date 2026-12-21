#version 150
uniform sampler2D Sampler0;
uniform vec4 Mist;
in vec2 uv;
in vec3 light;
in float fog;
out vec4 fragColor;

void main() {
    vec4 texel = texture(Sampler0, uv);
    if (texel.a < 0.1) discard;
    fragColor = vec4(mix(texel.rgb * light, Mist.rgb, fog), texel.a);
}
