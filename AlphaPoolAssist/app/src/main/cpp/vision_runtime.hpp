#pragma once
#include <opencv2/core.hpp>
#include <opencv2/imgproc.hpp>
#include <array>
#include <mutex>
#include <string>
#include <vector>
namespace pa {
struct VisionParams {
    int h_min=0,h_max=179,s_min=40,s_max=255,v_min=30,v_max=255;
    int hough_p1=100,hough_p2=25,r_min=5,r_max=30;
    double ema_alpha=.7;
    bool calibrated=false;
};
extern VisionParams g_params;
extern std::mutex visionMutex;
extern cv::Rect ignoredRegion;
extern bool calibrationRequested, debugRequested;
extern std::array<cv::Mat,5> debugImages;
extern cv::Mat previewHSV;
extern cv::Mat previewAllowed;
extern std::string observations;
bool setParam(VisionParams&,const std::string&,double);
void applyRange(const cv::Mat&,const VisionParams&,cv::Mat&);
std::vector<VisionParams> estimateRanges(const cv::Mat&,const cv::Mat&);
std::string calibrationJson();
}
