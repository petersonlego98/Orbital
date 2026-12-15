varying float v_depth;

void main(){
    //depth split over three bytes: depth textures are optional in GLES 2
    vec3 parts = fract(clamp(v_depth, 0.0, 0.9999) * vec3(1.0, 255.0, 65025.0));
    parts.xy -= parts.yz / 255.0;
    gl_FragColor = vec4(parts, 1.0);
}
