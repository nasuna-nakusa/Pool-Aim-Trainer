#include "model.hpp"
#include <iostream>
namespace pa {FrameResult processFrame(const uint8_t*,int,int,int){return {};}void resetTracking(){}}
int main(){pa::FrameResult f;f.valid=true;f.w=1280;f.h=720;f.balls={{1,400,300,10,.99,pa::BallType::CUE},{2,400,140,10,.88,pa::BallType::SOLID}};f.pockets={{{400,0},20}};std::cout<<pa::renderFrame(f,pa::planShots(f.balls,f.table,f.pockets,1))<<'\n';}
