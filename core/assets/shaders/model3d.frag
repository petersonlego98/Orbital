uniform sampler2D u_texture;
uniform vec3 u_campos;
uniform vec3 u_lightdir;
uniform vec3 u_tint;
uniform vec3 u_rim;
uniform float u_flash;
uniform float u_glow;
uniform float u_alpha;

varying vec3 v_normal;
varying vec3 v_world;
varying vec2 v_texCoords;

void main(){
    vec3 base = texture2D(u_texture, v_texCoords).rgb * u_tint;
    vec3 normal = normalize(v_normal);
    vec3 eye = normalize(u_campos - v_world);

    float light = 0.5 + 0.65 * max(dot(normal, normalize(u_lightdir)), 0.0);
    float edge = pow(1.0 - max(dot(normal, eye), 0.0), 3.0);

    //lamps and energy lines are the saturated texels of the sprites
    float high = max(base.r, max(base.g, base.b));
    float low = min(base.r, min(base.g, base.b));
    float lamp = smoothstep(0.25, 0.5, high - low) * u_glow;

    vec3 color = base * mix(light, 1.25, min(lamp, 1.0)) + u_rim * edge;
    gl_FragColor = vec4(mix(color, vec3(1.0), u_flash), u_alpha);
}
