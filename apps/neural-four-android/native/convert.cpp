#include "excitation.h"
#include "teacher.h"
#include "train.h"
#include "drive_pair.h"
#include <jni.h>
#include <array>
#include <stdexcept>
#include <string>

namespace nf {
namespace {
constexpr int rate=44100;
constexpr int test=rate*9;
using Signal=std::vector<float>;
using Weights=std::array<float,PAIR_WEIGHTS>;

// Match adapt.py's scipy.signal.resample_poly defaults (zero extension,
// centered FIR with half-length 10*max(up,down), Kaiser beta 5).
double i0(double v) {
    double sum=1,term=1;
    for(int i=1;i<=20;++i) { term*=v*v/(4*i*i); sum+=term; }
    return sum;
}
Signal resample(const Signal& x,int up,int down) {
    const int m=std::max(up,down), half=10*m, n=int(x.size());
    std::vector<double> h(half*2+1);
    double sum=0;
    for(int i=-half;i<=half;++i) {
        double u=3.141592653589793*i/m, a=double(i)/half;
        sum+=h[i+half]=(i?std::sin(u)/u:1.)*i0(5*std::sqrt(1-a*a));
    }
    for(double& k:h) k*=up/sum;
    Signal y((x.size()*up+down-1)/down);
    for(int j=0;j<int(y.size());++j) {
        const int center=j*down;
        double s=0;
        int end=std::min(n-1,(center+half)/up);
        for(int i=std::max(0,(center-half+up-1)/up);i<=end;i++)
            s+=x[i]*h[half+center-up*i];
        y[j]=float(s);
    }
    return y;
}

void guard(const Signal& y) {
    double energy=0;
    for(float f:y) {
        if(!std::isfinite(f) || std::abs(f)>1.05f || std::abs(f)==1.f)
            throw std::runtime_error("Nível de saída fora da faixa. Use uma captura com menos ganho.");
        energy+=double(f)*f;
    }
    if(energy<1e-6*y.size()) throw std::runtime_error("Sinal de referência quase silencioso");
}

// Use the actual two-sample kernel compiled for the pedal. No audio or IR
// is saved. The final 9 seconds are not used for fitting or model selection.
std::array<double,2> score(const Signal& x,const Signal& y,const Weights& w,bool drive) {
    CompactPairState state{};
    float history[PAIR_HISTORY_FLOATS]={};
    double sx=0,sy=0,xx=0,xy=0,yy=0,err=0;
    const int start=int(x.size())-test;
    for(int i=start-1644;i<int(x.size());i+=2) {
        float out[2];
        (drive?drive_process_pair:compact_process_pair)(w.data(),history,&state,x[i],x[i+1],out,out+1);
        for(int j=0;j<2;j++) {
            double a=out[j], b=y[i+j];
            if(!std::isfinite(a) || std::abs(a)>=8)
                throw std::runtime_error("Saída fora do limite do DSP");
            if(i>=start) {
                sx+=a; sy+=b; xx+=a*a; xy+=a*b; yy+=b*b;
                err+=(a-b)*(a-b);
            }
        }
    }
    double vx=xx-sx*sx/test, vy=yy-sy*sy/test;
    if(vx<=1e-10 || vy<=1e-10) throw std::runtime_error("Validação sem sinal suficiente");
    double cor=(xy-sx*sy/test)/std::sqrt(vx*vy);
    return {err/yy,std::clamp(cor,-1.,1.)};
}
} // namespace

extern "C" JNIEXPORT jdoubleArray JNICALL
Java_io_github_fredericxs_neuralfour_Converter_distill(JNIEnv* env,jobject self,jstring file,
                                                       jint hz,jint mode,jbyteArray result) {
    try {
        const int bytes=result?env->GetArrayLength(result):0;
        const bool drive=bytes==DRIVE_WEIGHTS*4;
        if(mode<0 || mode>2 || (hz!=44100 && hz!=48000) || !file || (!drive && bytes!=PAIR_WEIGHTS*4))
            throw std::runtime_error("Entrada incompatível");
        auto type=env->GetObjectClass(self);
        auto progress=env->GetMethodID(type,"progress","(IIF)Z");
        if(!progress) return nullptr;
        auto report=[&](int phase,int percent,float error=-1) {
            auto ok=env->CallBooleanMethod(self,progress,phase,percent,double(error));
            if(env->ExceptionCheck() || !ok) throw std::runtime_error("Conversão cancelada");
        };
        const char* name=env->GetStringUTFChars(file,nullptr);
        if(!name) return nullptr;
        std::string path(name);
        env->ReleaseStringUTFChars(file,name);
        report(0,0);
        // All modes reserve the same independently seeded final nine seconds.
        constexpr int seconds[]={54,96,190};
        constexpr int steps[]={20000,40000,80000};
        Signal x=excitation(seconds[mode]), y;
        {
            Signal in=hz==rate?x:resample(x,160,147);
            Signal wet(in.size());
            render(path,in.data(),wet.data(),int(in.size()),hz,[&](int p){report(1,p);});
            y=hz==rate?std::move(wet):resample(wet,147,160);
        }
        if(y.size()!=x.size()) throw std::runtime_error("Taxas incompatíveis");
        guard(y);
        Weights w{};
        report(2,0);
        (drive?trainDrive:train)(x.data(),y.data(),int(x.size()),w.data(),steps[mode],[&](int p,float esr){report(2,p,esr);});
        report(3,0);
        auto quality=score(x,y,w,drive);
        report(3,100);
        jdoubleArray scores=env->NewDoubleArray(2);
        if(!scores) return nullptr;
        env->SetDoubleArrayRegion(scores,0,2,quality.data());
        if(quality[0]<=.05 && quality[1]>=.95)
            env->SetByteArrayRegion(result,0,bytes,reinterpret_cast<const jbyte*>(w.data()));
        return scores;
    } catch(const std::exception& e) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),e.what());
    } catch(...) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),"Erro de conversão");
    }
    return nullptr;
}
}
