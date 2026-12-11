#pragma once
#include <array>
#include <cmath>
#include <cstdint>
#include <string>
#include <vector>
#include <algorithm>
namespace pa {
struct Point2f {
    double x=0,y=0;
    Point2f operator+(Point2f b) const{return {x+b.x,y+b.y};}
    Point2f operator-(Point2f b) const{return {x-b.x,y-b.y};}
    Point2f operator*(double s) const{return {x*s,y*s};}
    double dot(Point2f b) const{return x*b.x+y*b.y;}
    double norm() const{return std::hypot(x,y);}
    Point2f unit() const{double n=norm();return n>1e-9?*this*(1/n):Point2f{};}
};
inline double distance(Point2f a,Point2f b){return (a-b).norm();}
inline double normalize_angle(double a){return std::remainder(a,360.0);}
inline double angle_between(Point2f a,Point2f b){return std::acos(std::clamp(a.unit().dot(b.unit()),-1.0,1.0))*180/3.141592653589793;}
enum class BallType { SOLID, STRIPE, EIGHT, CUE, UNKNOWN };
struct Ball { int id=-1; double x=0,y=0,r=0,confidence=0; BallType type=BallType::UNKNOWN; Point2f p()const{return {x,y};} };
struct TableCalibration {
    std::array<double,9> homography{}; // original frame -> rectified table
    std::array<double,9> inverse{};
    std::array<Point2f,4> corners{};
    double width_px=800,height_px=400;
};
struct Pocket { Point2f center; double radius=20; };
struct ShotPlan {int target_ball_id=-1; int pocket_id=-1; Point2f ghost_pos,cue_pos,target_pos,pocket_pos; double shot_angle_deg=0,cut_angle_deg=0,difficulty=0; bool bank=false; std::vector<Point2f> cue_path,target_path,approach_path;};
struct FrameResult {std::vector<Ball> balls;TableCalibration table;std::vector<Pocket> pockets;bool valid=false;int w=0,h=0;std::string reason="frame_invalido";std::vector<Point2f> rejected;};
struct TraceResult {std::vector<Point2f> cue_path,target_path;int hit_ball_id=-1;Point2f contact_point;bool pocketed=false;};
FrameResult processFrame(const uint8_t*,int,int,int);
void resetTracking();
std::vector<ShotPlan> planShots(const std::vector<Ball>&,const TableCalibration&,const std::vector<Pocket>&,int);
TraceResult traceShot(Point2f,Point2f,double,const std::vector<Ball>&,const TableCalibration&,const std::vector<Pocket>&,int cueId);
bool point_on_segment_linearly_ahead(Point2f,Point2f,Point2f,double);
std::string frameJson(const FrameResult&);
std::string plansJson(const std::vector<ShotPlan>&);
std::string renderFrame(const FrameResult&,const std::vector<ShotPlan>&);
}
