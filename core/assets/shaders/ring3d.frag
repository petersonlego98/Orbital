//planetary ring on a flat square; the normal of the mesh carries the offset from the centre of the planet
uniform vec3 u_lightdir;
uniform vec3 u_mid;
uniform vec3 u_high;
//radius of the planet, inner and outer edge in radii, where the gap is (0 to 1)
uniform vec4 u_shape;
uniform float u_seed;
uniform float u_time;
varying vec3 v_local;
varying vec3 v_normal;
varying vec3 v_color;
varying vec3 v_radial;

void main(){
    vec3 offset = v_normal / u_shape.x;
    float r = length(offset);
    if(r < u_shape.y || r > u_shape.z) discard;
    float t = (r - u_shape.y) / (u_shape.z - u_shape.y);
    float wide = dust(vec3(t * 9.0, u_seed, 1.0));
    float thin = dust(vec3(t * 46.0, u_seed, 5.0));
    float hair = dust(vec3(t * 170.0, u_seed, 9.0));
    float grain = dust(offset * 95.0 + u_time * 0.02) * 0.5 + dust(offset * 37.0) * 0.5;
    float body = smoothstep(0.0, 0.05, t) * (1.0 - smoothstep(0.90, 1.0, t));
    float gap = smoothstep(0.018, 0.042, abs(t - u_shape.w)) * smoothstep(0.004, 0.014, abs(t - 0.83));
    float dense = body * gap * clamp(0.18 + wide * 0.62 + thin * 0.42 + hair * 0.22 - 0.34, 0.0, 1.0);

    //shadow of the planet across the ring
    float along = dot(offset, u_lightdir);
    float across = length(offset - u_lightdir * along);
    float lit = along < 0.0 ? smoothstep(0.94, 1.05, across) : 1.0;
    vec3 color = mix(u_mid, u_high, clamp(wide * 0.5 + hair * 0.6, 0.0, 1.0)) * (0.62 + grain * 0.62);
    float spark = smoothstep(0.80, 0.95, dust(offset * 160.0 + u_time * 0.05)) * 0.7;
    gl_FragColor = vec4(color * (0.06 + lit * (0.98 + spark)), dense * 0.92);
}
