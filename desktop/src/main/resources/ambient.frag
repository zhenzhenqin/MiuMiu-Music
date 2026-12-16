#version 150
in vec2 uv;
out vec4 fragColor;
uniform sampler2D u_Old;
uniform sampler2D u_New;
uniform float u_Mix;
uniform float u_Seconds;
uniform vec4 u_Accent;
void main(){
    vec2 p=vec2(uv.x,1.-uv.y);
    float t=u_Seconds*.14;
    vec2 q=p*.78+.11+.09*vec2(sin(t+p.y*4.),cos(t*.83+p.x*4.));
    vec3 art=mix(textureLod(u_Old,q,6.).rgb,textureLod(u_New,q,6.).rgb,u_Mix);
    float light=exp(-2.7*length(p-vec2(.28+.09*sin(t),.36)));
    float glow=.5+.5*sin(p.x*4.-p.y*3.+t);
    vec3 base=vec3(.048,.048,.064);
    vec3 tint=mix(vec3(dot(art,vec3(.3,.6,.1))),art,.76);
    vec3 result=base+tint*(.13+.27*light+.08*glow)+u_Accent.rgb*light*.09;
    result+=u_Accent.rgb*.095*exp(-4.*length(p-vec2(.57+.24*sin(t),.95)));
    float grain=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453);
    fragColor=vec4(result+(grain-.5)*.009,1.);
}
