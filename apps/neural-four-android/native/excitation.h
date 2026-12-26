#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace nf {
// Locally generated system identification signal. No recordings or user IRs.
// Varied crest factors, levels and decay rates exercise the amplifier's gain curve.
inline std::vector<float> excitation(int seconds) {
    constexpr int rate=44100;
    constexpr double tau=6.283185307179586;
    std::vector<float> x(seconds*rate);
    uint32_t state=82431;
    auto unit=[&](){
        state^=state<<13; state^=state>>17; state^=state<<5;
        return (state>>8)*(1.0/16777216);
    };
    for(int section=0;section<2;section++) {
        int start=(section?(seconds-9)*rate:0)+rate/50, end=((section?seconds:seconds-10)*rate);
        if(section) state=319477;
        for(int t=start;t<end;) {
            const double f=46.0*std::pow(8.0,unit());
            const double level=section ? 0.013*std::pow(14,unit()) : .006*std::pow(68,unit());
            const double damp=3.0+unit()*15, color=unit();
            const int n=std::min(int(rate*(.07+.37*unit())),end-t);
            std::vector<float> block(n);
            double l=0,h=0,z=0;
            for(int j=0;j<n;j++){
                const double noise=unit()+unit()+unit()-1.5;
                h+=.011*(noise-h);
                l+=(.056+.18*color)*(noise-l);
                z+=.32*(l-h-z);
                block[j]=z*(color+.14);
            }
            for(int k=1;k<=26 && f*k<4600;k++) {
                const double omega=tau*f*k*(1+.007*unit())/rate;
                const double a=(unit()-.46)*std::pow(k,-.62)*(1.82-.6*color);
                const double phase=tau*unit();
                for(int j=0;j<n;j++) block[j]+=float(a*std::sin(phase+omega*j));
            }
            for(int j=0;j<n;j++){
                double env=std::exp(-j*damp/rate)*(1.+1.15*std::exp(-j*.0075))*std::min({1.,j*.04,(n-1-j)*.005});
                x[t+j]=float(.92*std::tanh(level*block[j]*env/.92));
            }
            t+=n;
        }
    }
    return x;
}
}
