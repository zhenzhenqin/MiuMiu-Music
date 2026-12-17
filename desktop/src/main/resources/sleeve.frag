#version 150
in vec2 uv;
out vec4 fragColor;
uniform sampler2D u_Old;
uniform sampler2D u_New;
uniform float u_Mix;
uniform float u_Side;
void main(){
    vec2 p=(uv-.5)*1.24;
    vec2 q=abs(p*u_Side)-(.5*u_Side-16.);
    float d=length(max(q,0.))+min(0.,max(q.x,q.y))-16.;
    vec3 col=mix(texture(u_Old,p+.5).rgb,texture(u_New,p+.5).rgb,u_Mix);
    float aa=max(.6,fwidth(d));
    float mask=1.-smoothstep(-aa,0.,d);
    vec2 s=abs((p-vec2(.0,.038))*u_Side)-(.465*u_Side-20.);
    float shadow=.62*(1.-smoothstep(-.0375*u_Side,.105*u_Side,length(max(s,0.))-20.));
    col+=.075*(1.-smoothstep(0.,1.6,abs(d)));
    fragColor=vec4(col*mask,mask+shadow*(1.-mask));
}
