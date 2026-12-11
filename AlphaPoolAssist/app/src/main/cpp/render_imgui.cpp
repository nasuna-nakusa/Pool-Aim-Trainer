#include "model.hpp"
namespace pa {std::string renderFrame(const FrameResult&f,const std::vector<ShotPlan>&p){return "{\"frame\":"+frameJson(f)+",\"plans\":"+plansJson(p)+"}";}}
