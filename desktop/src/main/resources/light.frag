#version 150
in vec2 uv;
out vec4 fragColor;
uniform float u_Seconds;

// Moving silk folds. All inputs are local, time can be frozen for A/B capture.
void main() {
    vec2 p = uv;
    float t = u_Seconds * .23;
    p.x += .08*sin(t+p.y*4.);
    float y = p.y + .22*sin(4.9*p.x+t) + .13*cos(7.*p.x-.7*t) - .11*p.x;
    vec3 c = mix(vec3(.045,.045,.18),vec3(.19,.095,.44),p.y);
    c += vec3(.12,.40,.74)*exp(-4.*abs(y-.70))*(1.-p.x);
    c += vec3(.84,.16,.36)*exp(-4.*abs(y-.37))*smoothstep(.16,.85,p.x);
    for(int i=0;i<4;i++){
        float f=float(i);
        float d=y-.23-.145*f+.055*sin(8.*p.x+f+t);
        vec3 col=mix(vec3(.09,.55,.88),vec3(1.,.32,.26),smoothstep(.12,.92,p.x+.1*f));
        c+=col*(.42*exp(-abs(d)*16.)+.26*exp(-abs(d)*135.))*smoothstep(-.009,.002,d);
    }
    c *= .96-.45*length(uv-.5);
    fragColor=vec4(c,1.);
}
