attribute vec4 a_position;
attribute vec3 a_normal;
attribute vec4 a_color;

uniform mat4 u_proj;

varying vec3 v_world;
varying vec3 v_normal;
//height tone, ridges, how cleared the ground is
varying vec3 v_masks;

void main(){
    v_world = a_position.xyz;
    v_normal = a_normal;
    v_masks = a_color.rgb;
    gl_Position = u_proj * a_position;
}
