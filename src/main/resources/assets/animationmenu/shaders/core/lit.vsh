#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 Wind;
uniform vec4 Mist;
out vec2 uv;
out vec3 light;
out float fog;

void main() {
    vec3 p = Position;
    if (Color.a > 0.01) {
        float phase = dot(p.xz, vec2(0.72, 0.43)) + Wind.x;
        p.xz += Wind.y * Color.a * vec2(sin(phase), 0.48*cos(phase + p.y*0.37));
    }
    vec4 view = ModelViewMat * vec4(p, 1.0);
    gl_Position = ProjMat * view;
    uv = UV0;
    light = Color.rgb * 2.0;
    fog = 1.0 - exp(-Mist.w * max(0.0, length(view.xyz)-4.0));
}
