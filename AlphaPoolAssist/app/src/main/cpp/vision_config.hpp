#pragma once
#include <array>
namespace pa::cfg {
inline constexpr int input_width=1280, table_width=800, table_height=400;
inline constexpr std::array<int,3> felt_lo{35,40,30},felt_hi{85,255,255};
inline constexpr std::array<int,3> blue_lo{86,65,65},blue_hi{110,255,255};
inline constexpr int blur=5,close_kernel=7,open_kernel=5;
inline constexpr double min_table_area=.30,min_aspect=1.65,max_aspect=2.40;
inline constexpr int canny_low=60,canny_high=150,hough_line_votes=60;
inline constexpr double hough_dp=1.2,hough_min_dist=16,hough_p1=100,hough_p2=25;
inline constexpr int min_radius=8,max_radius=18;
inline constexpr double radius_tolerance=.30;
inline constexpr int white_s=40,white_v=200,black_v=50;
inline constexpr double white_fraction=.70,black_fraction=.65,stripe_fraction=.30,min_confidence=.60;
// OpenCV hue domain [0,179]. Burgundy/red cannot be reliably separated by hue alone.
inline constexpr std::array<double,7> color_hues{28,110,0,140,15,60,175};
inline constexpr double hue_sigma=10;
inline constexpr std::array<std::array<double,2>,6> pocket_positions{{{0,0},{.5,0},{1,0},{0,1},{.5,1},{1,1}}};
inline constexpr double pocket_radius=20,pocket_search=25;
inline constexpr int pocket_dark=30,track_frames=3;
inline constexpr double ema_alpha=.70,track_gate=2.0;
inline constexpr double rail_restitution=.95,ball_restitution=.98,friction=.0005;
inline constexpr double step_px=1.0;inline constexpr int max_steps=2000;
inline constexpr double cut_weight=1.5,cue_distance_weight=.5,target_distance_weight=.3,bank_penalty=35,blocker_penalty=50,max_cut=78;
}
