uniform vec3 u_lightdir;
uniform float u_detail;
varying vec3 v_local;
varying vec3 v_normal;
varying vec3 v_color;
varying vec3 v_radial;

void main(){
    float horizon = dot(normalize(v_radial), u_lightdir);
    float incidence = max(0.0, dot(normalize(v_normal), u_lightdir));
    float light = smoothstep(-0.085, 0.085, horizon) * pow(incidence, 0.68);
    float detail = 1.0;
    if(u_detail > 0.5){
        vec3 p = normalize(v_local);
        detail += 0.27 * (dust(p * 76.0) - 0.5) + 0.19 * (dust(p * 182.0) - 0.5);
    }
    vec3 tint = vec3(0.064, 0.078, 0.11) + vec3(1.04, 1.02, 0.99) * light;
    gl_FragColor = vec4(v_color * detail * tint, 1.0);
}
