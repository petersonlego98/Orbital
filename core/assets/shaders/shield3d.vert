attribute vec4 a_position;

uniform mat4 u_proj;
uniform mat4 u_trans;

varying vec3 v_local;
varying vec3 v_world;

void main(){
    vec4 world = u_trans * a_position;
    //the bubble model is a sphere of radius 0.5
    v_local = a_position.xyz * 2.0;
    v_world = world.xyz;
    gl_Position = u_proj * world;
}
