#include "drive_pair.h"

static const unsigned char drive_dilations[PAIR_LAYERS]={1,3,7,17,41,101,239,1,3,7,17,41,101,239};
#ifdef __TI_COMPILER_VERSION__
#pragma FUNC_ALWAYS_INLINE(drive_process_pair)
#endif
void drive_process_pair(const float * w, float * history, CompactPairState * s,
                        float x0,float x1,float *out0,float *out1)
{
    float a=w[0]*x0,b=w[1]*x0,c=w[0]*x1,d=w[1]*x1;
    float h0=0,h1=0,h2=0,h3=0;
    int layer;
    w+=2;
    for(layer=0;layer<PAIR_LAYERS;layer++,w+=22) {
        int k=drive_dilations[layer], cap=2*k+2, p=s->layer_pos[layer];
        int oldest=p+2, mid=p+k+2, mid1;
        /* p and oldest are always even. The middle tap can wrap between lanes. */
        if(oldest>=cap) oldest-=cap;
        if(mid>=cap) mid-=cap;
        mid1=mid+1;
        if(mid1==cap) mid1=0;
        history[2*p]=a; history[2*p+1]=b;
        history[2*p+2]=c; history[2*p+3]=d;
        {
            float z[4];
            int j;
#ifdef __TI_COMPILER_VERSION__
#pragma UNROLL(2)
#endif
            for(j=0;j<2;j++) {
                const float *v=w+6*j;
                float y0=(w[12+j]+v[0]*history[2*oldest]+v[2]*a+v[4]*history[2*mid+1])
                       +(v[1]*history[2*mid]+v[3]*history[2*oldest+1]+v[5]*b);
                float y1=(w[12+j]+v[0]*history[2*oldest+2]+v[2]*c+v[4]*history[2*mid1+1])
                       +(v[1]*history[2*mid1]+v[3]*history[2*oldest+3]+v[5]*d);
                y0+=w[14+j]*x0; y1+=w[14+j]*x1;
                z[j]=y0<0?y0*.01f:y0; z[j+2]=y1<0?y1*.01f:y1;
            }
            h0+=z[0]; h1+=z[1]; h2+=z[2]; h3+=z[3];
            a+=w[20]+w[16]*z[0]+w[17]*z[1];
            b+=w[21]+w[18]*z[0]+w[19]*z[1];
            c+=w[20]+w[16]*z[2]+w[17]*z[3];
            d+=w[21]+w[18]*z[2]+w[19]*z[3];
        }
        s->layer_pos[layer]=(uint16_t)oldest;
        history+=2*cap;
    }
    {
        int p=s->head_pos, q=p==8?0:p+1, r=q==8?0:q+1, i;
        float y0=w[16],y1=w[16],t0=0,t1=0;
        history[2*p]=h0; history[2*p+1]=h1;
        history[2*q]=h2; history[2*q+1]=h3;
        s->head_pos=(uint16_t)r;
        for(i=0;i<8;i++) {
            int next=r==8?0:r+1;
            y0+=history[2*r]*w[i]; t0+=history[2*r+1]*w[i+8];
            y1+=history[2*next]*w[i]; t1+=history[2*next+1]*w[i+8];
            r=next;
        }
        *out0=(y0+t0)*w[17]; *out1=(y1+t1)*w[17];
    }
}
