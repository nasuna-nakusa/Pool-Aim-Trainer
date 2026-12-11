#include "vision_runtime.hpp"
#include <jni.h>
#include <opencv2/imgcodecs.hpp>
#include <algorithm>
#include <cmath>
#include <sstream>
#include <locale>
namespace pa {
VisionParams g_params;
std::mutex visionMutex;
cv::Rect ignoredRegion;
bool calibrationRequested=false,debugRequested=false;
std::array<cv::Mat,5> debugImages;
cv::Mat previewHSV,previewAllowed;
std::string observations="{}";
bool setParam(VisionParams&p,const std::string&k,double v){
    if(!std::isfinite(v))return false;
    int n=int(std::round(std::clamp(v,-1000.,1000.)));
    if(k=="h_min")p.h_min=std::clamp(n,0,179);
    else if(k=="h_max")p.h_max=std::clamp(n,0,179);
    else if(k=="s_min")p.s_min=std::clamp(n,0,p.s_max);
    else if(k=="s_max")p.s_max=std::clamp(n,p.s_min,255);
    else if(k=="v_min")p.v_min=std::clamp(n,0,p.v_max);
    else if(k=="v_max")p.v_max=std::clamp(n,p.v_min,255);
    else if(k=="hough_p1")p.hough_p1=std::clamp(n,20,250);
    else if(k=="hough_p2")p.hough_p2=std::clamp(n,10,50);
    else if(k=="r_min")p.r_min=std::clamp(n,5,p.r_max);
    else if(k=="r_max")p.r_max=std::clamp(n,p.r_min,30);
    else if(k=="ema_alpha")p.ema_alpha=std::clamp(v,.05,1.);
    else return false;
    return true;
}
void applyRange(const cv::Mat&h,const VisionParams&p,cv::Mat&m){
    if(p.h_min<=p.h_max)cv::inRange(h,cv::Scalar(p.h_min,p.s_min,p.v_min),cv::Scalar(p.h_max,p.s_max,p.v_max),m);
    else{cv::Mat b;cv::inRange(h,cv::Scalar(p.h_min,p.s_min,p.v_min),cv::Scalar(179,p.s_max,p.v_max),m);cv::inRange(h,cv::Scalar(0,p.s_min,p.v_min),cv::Scalar(p.h_max,p.s_max,p.v_max),b);cv::bitwise_or(m,b,m);}
}
std::vector<VisionParams> estimateRanges(const cv::Mat&hsv,const cv::Mat&allowed){
    std::vector<cv::Vec3b> colors;
    int step=std::max(1,int(std::sqrt(double(hsv.total())/14000.)));
    for(int y=0;y<hsv.rows;y+=step)for(int x=0;x<hsv.cols;x+=step)if(allowed.empty()||allowed.at<uchar>(y,x))colors.push_back(hsv.at<cv::Vec3b>(y,x));
    if(colors.size()<30)return {};
    cv::Mat data(int(colors.size()),4,CV_32F);
    for(size_t i=0;i<colors.size();++i){auto c=colors[i];double a=c[0]*CV_PI/90.;float s=c[1]/255.f;data.at<float>(int(i),0)=s*std::cos(a);data.at<float>(int(i),1)=s*std::sin(a);data.at<float>(int(i),2)=s;data.at<float>(int(i),3)=c[2]/255.f;}
    cv::Mat labels,centers;cv::kmeans(data,3,labels,cv::TermCriteria(cv::TermCriteria::EPS|cv::TermCriteria::MAX_ITER,40,.002),3,cv::KMEANS_PP_CENTERS,centers);
    std::vector<VisionParams> out;
    auto percentile=[](std::vector<int> v,double q){std::sort(v.begin(),v.end());return v[size_t(q*(v.size()-1))];};
    for(int k=0;k<3;++k){double a=std::atan2(centers.at<float>(k,1),centers.at<float>(k,0))*90/CV_PI;int mid=(int(std::round(a))+180)%180;std::vector<int> hs,ss,vs;
        for(size_t i=0;i<colors.size();++i)if(labels.at<int>(int(i))==k&&colors[i][1]>=25&&colors[i][2]>=25){auto c=colors[i];hs.push_back((int(c[0])-mid+270)%180-90);ss.push_back(c[1]);vs.push_back(c[2]);}
        if(hs.size()<colors.size()/20||hs.size()<30)continue;
        VisionParams p=g_params;int lo=percentile(hs,.05)-4,hi=percentile(hs,.95)+4;
        if(hi-lo>=160){p.h_min=0;p.h_max=179;}else{p.h_min=(mid+lo+360)%180;p.h_max=(mid+hi+360)%180;}
        p.s_min=std::max(20,percentile(ss,.05)-18);p.s_max=std::min(255,percentile(ss,.95)+18);
        p.v_min=std::max(15,percentile(vs,.05)-22);p.v_max=std::min(255,percentile(vs,.95)+22);
        out.push_back(p);
    }return out;
}
std::string calibrationJson(){auto&p=g_params;std::ostringstream o;o.imbue(std::locale::classic());o<<"{\"calibrated\":"<<(p.calibrated?1:0)<<",\"h_min\":"<<p.h_min<<",\"h_max\":"<<p.h_max<<",\"s_min\":"<<p.s_min<<",\"s_max\":"<<p.s_max<<",\"v_min\":"<<p.v_min<<",\"v_max\":"<<p.v_max<<",\"hough_p1\":"<<p.hough_p1<<",\"hough_p2\":"<<p.hough_p2<<",\"r_min\":"<<p.r_min<<",\"r_max\":"<<p.r_max<<",\"ema_alpha\":"<<p.ema_alpha<<",\"observations\":"<<observations<<"}";return o.str();}
}
namespace {
std::string str(JNIEnv*e,jstring s){if(!s)return {};const char*p=e->GetStringUTFChars(s,nullptr);if(!p)return {};std::string v(p);e->ReleaseStringUTFChars(s,p);return v;}
jbyteArray png(JNIEnv*e,const cv::Mat&m){if(m.empty())return nullptr;std::vector<uchar>b;if(!cv::imencode(".png",m,b))return nullptr;auto a=e->NewByteArray(jsize(b.size()));if(a)e->SetByteArrayRegion(a,0,jsize(b.size()),reinterpret_cast<const jbyte*>(b.data()));return a;}
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_alpha_poolassist_NativeBridge_nativeSetCalibration(JNIEnv*e,jobject,jstring json){std::lock_guard<std::mutex>l(pa::visionMutex);try{std::string raw=str(e,json);cv::FileStorage f(raw,cv::FileStorage::READ|cv::FileStorage::MEMORY|cv::FileStorage::FORMAT_JSON);if(!f.isOpened())return JNI_FALSE;pa::VisionParams p;for(auto k:{"h_min","h_max","s_max","s_min","v_max","v_min","hough_p1","hough_p2","r_max","r_min","ema_alpha"}){auto n=f[k];if(!n.empty()&&(n.isInt()||n.isReal()))pa::setParam(p,k,double(n));}auto c=f["calibrated"];p.calibrated=!c.empty()&&int(c)!=0;pa::g_params=p;auto node=f["observations"];if(node.isMap()){const auto key=raw.find("\"observations\"");const auto first=key==std::string::npos?key:raw.find('{',key);const auto last=raw.rfind('}');if(first!=std::string::npos&&last!=std::string::npos&&last>first){const auto close=raw.rfind('}',last-1);if(close!=std::string::npos&&close>=first)pa::observations=raw.substr(first,close-first+1);}}return JNI_TRUE;}catch(...){return JNI_FALSE;}}
extern "C" JNIEXPORT jstring JNICALL Java_com_alpha_poolassist_NativeBridge_nativeGetCalibration(JNIEnv*e,jobject){std::lock_guard<std::mutex>l(pa::visionMutex);return e->NewStringUTF(pa::calibrationJson().c_str());}
extern "C" JNIEXPORT jboolean JNICALL Java_com_alpha_poolassist_NativeBridge_nativeSetVisionParam(JNIEnv*e,jobject,jstring key,jfloat value){std::lock_guard<std::mutex>l(pa::visionMutex);bool ok=pa::setParam(pa::g_params,str(e,key),value);if(ok&&(str(e,key)=="h_min"||str(e,key)=="h_max"||str(e,key)=="s_min"||str(e,key)=="s_max"||str(e,key)=="v_min"||str(e,key)=="v_max"))pa::g_params.calibrated=true;return ok?JNI_TRUE:JNI_FALSE;}
extern "C" JNIEXPORT void JNICALL Java_com_alpha_poolassist_NativeBridge_nativeRequestCalibration(JNIEnv*,jobject){std::lock_guard<std::mutex>l(pa::visionMutex);pa::calibrationRequested=true;}
extern "C" JNIEXPORT void JNICALL Java_com_alpha_poolassist_NativeBridge_nativeRequestDebug(JNIEnv*,jobject){std::lock_guard<std::mutex>l(pa::visionMutex);pa::debugRequested=true;}
extern "C" JNIEXPORT void JNICALL Java_com_alpha_poolassist_NativeBridge_nativeSetIgnoredRegion(JNIEnv*,jobject,jint x,jint y,jint w,jint h){std::lock_guard<std::mutex>l(pa::visionMutex);pa::ignoredRegion=cv::Rect(std::max(0,x),std::max(0,y),std::clamp(w,0,8192),std::clamp(h,0,8192));}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_alpha_poolassist_NativeBridge_nativeGetDebugImage(JNIEnv*e,jobject,jint i){std::lock_guard<std::mutex>l(pa::visionMutex);try{return i>=0&&i<5?png(e,pa::debugImages[size_t(i)]):nullptr;}catch(...){return nullptr;}}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_alpha_poolassist_NativeBridge_nativeGetMaskPreview(JNIEnv*e,jobject){std::lock_guard<std::mutex>l(pa::visionMutex);try{if(pa::previewHSV.empty())return nullptr;cv::Mat m;pa::applyRange(pa::previewHSV,pa::g_params,m);if(!pa::previewAllowed.empty())cv::bitwise_and(m,pa::previewAllowed,m);return png(e,m);}catch(...){return nullptr;}}
