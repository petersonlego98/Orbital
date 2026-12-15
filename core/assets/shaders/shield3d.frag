uniform vec3 u_campos;
uniform vec3 u_center;
uniform vec3 u_hit;
uniform vec3 u_color;
//time since the hit (0 to 1) and overall strength
uniform float u_fin;
uniform float u_power;

varying vec3 v_local;
varying vec3 v_world;

float hexagons(vec2 p){
    p = abs(mod(p, vec2(1.0, 1.732)) - vec2(0.5, 0.866));
    float a = max(p.x, dot(p, vec2(0.5, 0.866)));
    vec2 q = abs(p - vec2(0.5, 0.866));
    float b = max(q.x, dot(q, vec2(0.5, 0.866)));
    return smoothstep(0.40, 0.49, min(a, b));
}

void main(){
    vec3 n = normalize(v_local);
    vec3 w = n * n;
    float grid = hexagons(v_local.yz * 6.0) * w.x + hexagons(v_local.xz * 6.0) * w.y + hexagons(v_local.xy * 6.0) * w.z;
    float edge = pow(1.0 - abs(dot(normalize(v_world - u_center), normalize(u_campos - v_world))), 2.0);

    float d = distance(n, u_hit);
    float wave = exp(-pow((d - u_fin * 2.2) * 5.0, 2.0)) * (1.0 - u_fin);
    float spot = exp(-d * d * 5.0) * (1.0 - u_fin);
    float power = (spot * (0.35 + grid * 1.3) + wave * (0.2 + grid) + edge * 0.16 * (1.0 - u_fin)) * u_power;
    gl_FragColor = vec4(u_color * power, 0.0);
}
