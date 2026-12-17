//glowing gas around a star, on a quad turned to the viewer; the star has radius 1
uniform sampler2D u_texture;
uniform vec3 u_color;
uniform float u_seed;
uniform float u_time;

varying vec2 v_uv;

void main(){
    float r = length(v_uv);
    vec2 d = v_uv / max(r, 0.001);
    float h = max(r - 1.0, 0.0);
    //streamers: the texture barely changes outwards, so it reads as rays
    float wide = texture2D(u_texture, d * 0.23 + vec2(u_seed, h * 0.045 - u_time * 0.004)).b;
    float thin = texture2D(u_texture, d * 0.71 + vec2(h * 0.07 - u_time * 0.009, u_seed)).b;
    float rays = clamp(wide * 1.1 + thin * 0.7 - 0.42, 0.0, 1.0);
    float breath = 0.92 + 0.08 * sin(u_time * 0.7 + wide * 9.0);
    float gas = exp(-h * (6.4 - rays * 4.6)) * (0.10 + rays * rays * 0.95) * breath;
    float skin = exp(-h * 24.0);
    float light = (gas + skin * 0.8) * (1.0 - smoothstep(1.7, 2.6, r));
    vec3 color = mix(u_color, vec3(1.0, 0.95, 0.86), skin * 0.55 + rays * 0.12);
    gl_FragColor = vec4(color * light, 0.0);
}
