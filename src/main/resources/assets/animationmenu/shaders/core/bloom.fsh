#version 150
uniform sampler2D Sampler0;
uniform vec4 Glow;
in vec2 uv;
out vec4 fragColor;

vec3 bright(vec2 shift) {
    vec3 c = texture(Sampler0, uv + shift*Glow.xy).rgb;
    float peak = max(c.r, max(c.g, c.b));
    return c * max(peak-Glow.z, 0.0);
}

void main() {
    vec3 sum = bright(vec2(0)) * 4.0;
    sum += 2.0 * (bright(vec2(1,0)) + bright(vec2(-1,0)) +
                  bright(vec2(0,1)) + bright(vec2(0,-1)));
    sum += bright(vec2(1,1)) + bright(vec2(-1,1)) +
           bright(vec2(1,-1)) + bright(vec2(-1,-1));
    fragColor = vec4(sum * (Glow.w / 16.0), 0.0);
}
