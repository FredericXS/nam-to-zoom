#include "train.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <condition_variable>
#include <cstring>
#include <limits>
#include <memory>
#include <mutex>
#include <random>
#include <stdexcept>
#include <thread>

namespace nf {
namespace {
// Same order and dilations as compact_process_pair and the n2z Compact
// WaveNet. Time is contiguous so Clang can vectorize across a training crop.
constexpr int T=3072, Skip=1664, Jobs=3, Hz=44100;
constexpr int D[]={1,3,7,17,41,101,239,1,3,7,17,41,101,239};
template<int C> struct Trainer {
static constexpr int Bias=3*C*C, Mixin=Bias+C, Matrix=Mixin+C, Offset=Matrix+C*C;
static constexpr int Layer=Offset+C, Head=C+14*Layer, N=Head+C*8+2;
static_assert((C==2 && N==328) || (C==3 && N==659));
using Channels=float[C][T];
using Weights=std::array<float,N>;

#if defined(__clang__)
#define NF_REDUCE _Pragma("clang loop vectorize(enable)")
#else
#define NF_REDUCE
#endif

struct alignas(64) Batch {
    Channels r[15], a[14], head, dh, dr, da;
    float dy[T], pred[T];
    Weights g;

    float evaluate(const float *w, const float *x, const float *y, bool fit) {
        // Valid convolutions. Ignore incomplete history on the left of a crop.
        std::memset(head,0,sizeof(head));
        for(int c=0;c<C;c++)
            for(int t=0;t<T;t++) r[0][c][t]=w[c]*x[t];

        int start=0;
        for(int l=0;l<14;l++) {
            const float *u=w+C+Layer*l;
            start+=2*D[l];
            for(int c=0;c<C;c++) {
                for(int t=start;t<T;t++) a[l][c][t]=u[Bias+c]+x[t]*u[Mixin+c];
                for(int j=0;j<C;j++) for(int k=0;k<3;k++) {
                    int off=(2-k)*D[l];
                    float coeff=u[3*(C*c+j)+k];
                    for(int t=start;t<T;t++) a[l][c][t]+=r[l][j][t-off]*coeff;
                }
                for(int t=start;t<T;t++) {
                    float z=a[l][c][t];
                    z=z<0?z*.01f:z;
                    a[l][c][t]=z;
                    head[c][t]+=z;
                }
            }
            for(int c=0;c<C;c++) for(int t=start;t<T;t++) {
                float v=r[l][c][t]+u[Offset+c]+a[l][0][t]*u[Matrix+c*C]
                            +a[l][1][t]*u[Matrix+1+c*C];
                if constexpr(C==3) v+=a[l][2][t]*u[Matrix+2+c*C];
                r[l+1][c][t]=v;
            }
        }
        for(int t=Skip;t<T;t++) pred[t]=w[N-2];
        for(int c=0;c<C;c++) for(int k=0;k<8;k++)
            for(int t=Skip;t<T;t++) pred[t]+=head[c][t-7+k]*w[Head+c*8+k];

        float se=0,energy=0;
        NF_REDUCE
        for(int t=Skip;t<T;t++) {
            float e=pred[t]*w[N-1]-y[t];
            dy[t]=e*w[N-1];
            se+=e*e;
            energy+=y[t]*y[t];
        }
        if(!fit) return se;

        // Downweight high-energy transients without amplifying silent crops.
        float scale=1.f/std::sqrt(energy+3.f);
        for(int t=Skip;t<T;t++) dy[t]*=scale;
        std::memset(dh,0,sizeof(dh));
        std::memset(dr,0,sizeof(dr));
        float sum=0;
        NF_REDUCE
        for(int t=Skip;t<T;t++) sum+=dy[t];
        g[N-2]=sum;
        for(int c=0;c<C;c++) for(int k=0;k<8;k++) {
            int ix=Head+c*8+k;
            float s=0, coeff=w[ix];
            NF_REDUCE
            for(int t=Skip;t<T;t++) {
                s+=dy[t]*head[c][t-7+k];
                dh[c][t-7+k]+=dy[t]*coeff;
            }
            g[ix]=s;
        }

        // Backpropagate the skip sum, 1x1 residual, LeakyReLU and three taps.
        for(int l=13;l>=0;l--) {
            const float *u=w+C+Layer*l;
            float *v=g.data()+C+Layer*l;
            for(int c=0;c<C;c++) {
                float bias=0,mixin=0;
                NF_REDUCE
                for(int t=start;t<T;t++) {
                    float z=dh[c][t]+dr[0][t]*u[Matrix+c]+dr[1][t]*u[Matrix+C+c];
                    if constexpr(C==3) z+=dr[2][t]*u[Matrix+2*C+c];
                    float dz=a[l][c][t]<0?z*.01f:z;
                    da[c][t]=dz;
                    bias+=dz;
                    mixin+=dz*x[t];
                }
                v[Bias+c]=bias;
                v[Mixin+c]=mixin;
                float p=0,q=0,s=0,b=0;
                NF_REDUCE
                for(int t=start;t<T;t++) {
                    float z=dr[c][t];
                    p+=z*a[l][0][t];
                    q+=z*a[l][1][t];
                    if constexpr(C==3) s+=z*a[l][2][t];
                    b+=z;
                }
                v[Matrix+c*C]=p;
                v[Matrix+1+c*C]=q;
                if constexpr(C==3) v[Matrix+2+c*C]=s;
                v[Offset+c]=b;
            }
            for(int c=0;c<C;c++) for(int j=0;j<C;j++) for(int k=0;k<3;k++) {
                int off=(2-k)*D[l], ix=3*(C*c+j)+k;
                float coeff=u[ix], s=0;
                NF_REDUCE
                for(int t=start;t<T;t++) {
                    s+=da[c][t]*r[l][j][t-off];
                    dr[j][t-off]+=da[c][t]*coeff;
                }
                v[ix]=s;
            }
            start-=2*D[l];
        }
        for(int c=0;c<C;c++) {
            float s=0;
            NF_REDUCE
            for(int t=0;t<T;t++) s+=x[t]*dr[c][t];
            g[c]=s;
        }
        return se;
    }
};
#undef NF_REDUCE

// Two persistent workers plus the caller. The optimizer only changes weights
// after both workers have relinquished the current batch. A cancelled job
// unwinds through the same join path as a completed one.
class Pool {
    const float *x,*y,*weights;
    std::thread threads[Jobs-1];
    std::mutex mu;
    std::condition_variable work,done;
    int generation=0, pending=0;
    int pos[Jobs];
    bool stopping=false;

    void evaluate(int i) {
        batch[i].evaluate(weights,x+pos[i],y+pos[i],true);
    }
    void run(int i) {
        int seen=0;
        std::unique_lock<std::mutex> lock(mu);
        for(;;) {
            work.wait(lock,[&]{return stopping || generation!=seen;});
            if(stopping) return;
            seen=generation;
            lock.unlock();
            evaluate(i);
            lock.lock();
            if(--pending==0) done.notify_one();
        }
    }
    void stop() {
        {
            std::lock_guard<std::mutex> lock(mu);
            stopping=true;
        }
        work.notify_all();
        for(auto& t:threads) if(t.joinable()) t.join();
    }
public:
    std::unique_ptr<Batch[]> batch{new Batch[Jobs]};
    Pool(const float *a, const float *b, const float *w):x(a),y(b),weights(w) {
        try {
            for(int i=1;i<Jobs;i++) threads[i-1]=std::thread(&Pool::run,this,i);
        } catch(...) {
            stop();
            throw;
        }
    }
    ~Pool() { stop(); }
    void step(std::mt19937& rng, int first, int end) {
        {
            std::lock_guard<std::mutex> lock(mu);
            for(int& t:pos) t=first+int(rng()%(end-first-T));
            pending=Jobs-1;
            generation++;
        }
        work.notify_all();
        evaluate(0);
        std::unique_lock<std::mutex> lock(mu);
        done.wait(lock,[&]{return pending==0;});
    }
};

static void initialize(Weights& w) {
    std::mt19937 rng(19);
    auto random=[&](float p) { return (float(rng()%2000000)*1.e-6f-1.f)*p; };
    for(int i=0;i<C;i++) w[i]=random(1);
    for(int l=0;l<14;l++) {
        auto u=w.data()+C+Layer*l;
        for(int k=0;k<Bias;k++) u[k]=random(.45f);
        for(int k=Bias;k<Mixin;k++) u[k]=random(.06f);
        for(int k=Mixin;k<Matrix;k++) u[k]=random(.95f);
        for(int k=Matrix;k<Offset;k++) u[k]=random(.7f);
        for(int k=Offset;k<Layer;k++) u[k]=random(.06f);
    }
    for(int i=Head;i<N-2;i++) w[i]=random(.15f);
    w[N-2]=0;
    w[N-1]=.01f;
}

static void fit(const float *x, const float *y, int count, float *w, int steps,
           const std::function<void(int,float)>& progress) {
    if(!x || !y || !w || count<30*Hz || steps<1 || steps>100000)
        throw std::runtime_error("Duração ou treino inválido");

    // Mirror adapt.training_split, including the repeated 9s intro in the
    // desktop DI. Reserve a separate tuning excerpt before the final guard.
    constexpr int hold=9*Hz, guard=Hz/4;
    int first=std::equal(x,x+hold,x+count-hold)?hold+guard:0;
    int end=count-hold-guard;
    double energy=0;
    for(int i=first;i<end;i++) {
        if(!(std::abs(x[i])<=1 && std::abs(y[i])<=1.05f))
            throw std::runtime_error("Dados de treino fora do intervalo");
        energy+=double(y[i])*y[i];
    }
    if(energy<1.e-6*(end-first)) throw std::runtime_error("Resposta insuficiente para o treino");
    int tune=end-2*Hz;
    double den=0;
    for(int t=tune;t<=end-T;t+=T-Skip)
        for(int j=Skip;j<T;j++) den+=double(y[t+j])*y[t+j];
    if(den<1.e-6) throw std::runtime_error("Trecho de ajuste silencioso");

    Weights current, best, m{}, v{};
    std::copy_n(w,N,current.begin());
    bool empty=std::all_of(current.begin(),current.end(),[](float u){return u==0;});
    if(empty) initialize(current);
    if(current.back()!=.01f || !std::all_of(current.begin(),current.end(),
            [](float u){return std::abs(u)<=16;}))
        throw std::runtime_error("Pesos iniciais inválidos");
    float bestLoss=std::numeric_limits<float>::infinity();
    std::mt19937 rng(412);
    Pool pool(x,y,current.data());
    for(int iter=0;;iter++) {
        if(iter%250==0 || iter==steps) {
            double error=0;
            for(int t=tune;t<=end-T;t+=T-Skip)
                error+=pool.batch[0].evaluate(current.data(),x+t,y+t,false);
            float esr=float(error/den);
            if(!std::isfinite(esr)) throw std::runtime_error("Treino instável");
            if(esr<bestLoss) {
                bestLoss=esr;
                best=current;
            }
        }
        if(progress && (iter%50==0 || iter==steps)) progress(iter*100/steps,bestLoss);
        if(iter==steps) break;

        pool.step(rng,first,tune-guard);
        // Adam with cosine decay. The exported head scale is fixed.
        double decay=std::cos(iter*1.5707963267948966/steps);
        float lr=float((empty?.0037:.0008)*(.04+.96*decay*decay)
                   *std::sqrt(1-std::pow(.999,iter+1))/(1-std::pow(.9,iter+1)));
        for(int i=0;i<N-1;i++) {
            float g=0;
            for(int j=0;j<Jobs;j++) g+=pool.batch[j].g[i];
            m[i]=.9f*m[i]+.1f*g;
            v[i]=.999f*v[i]+.001f*g*g;
            current[i]-=lr*m[i]/(std::sqrt(v[i])+1.e-7f);
            if(!(std::abs(current[i])<=16)) throw std::runtime_error("Peso fora do intervalo");
        }
    }
    std::copy(best.begin(),best.end(),w);
}
};
}

void train(const float *x,const float *y,int count,float *w,int steps,
           const std::function<void(int,float)>& progress) {
    Trainer<3>::fit(x,y,count,w,steps,progress);
}
void trainDrive(const float *x,const float *y,int count,float *w,int steps,
                const std::function<void(int,float)>& progress) {
    Trainer<2>::fit(x,y,count,w,steps,progress);
}
}
