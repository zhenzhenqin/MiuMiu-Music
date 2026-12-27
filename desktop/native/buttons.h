#pragma once
#include <array>
#include <chrono>
#include <mutex>
#include <cstdint>

// Callbacks may run on WinRT threads after the window has already disconnected.
class Buttons {
    using Clock=std::chrono::steady_clock;
    struct Event { int key; int64_t generation; Clock::time_point when; };
    std::array<Event,64> queue{};
    std::mutex lock;
    size_t head=0,count=0;
    int64_t generation=-1;
    uint64_t epoch=0;
    bool active=false;
public:
    uint64_t start() {
        std::lock_guard guard(lock);
        count=head=0;
        generation=-1;
        active=true;
        return ++epoch;
    }
    void stop() {
        std::lock_guard guard(lock);
        active=false;
        count=0;
    }
    void track(int64_t id) {
        std::lock_guard guard(lock);
        generation=id;
    }
    bool push(uint64_t source,int key,Clock::time_point now=Clock::now()) {
        std::lock_guard guard(lock);
        if (!active || source!=epoch || generation<0 || count==queue.size()) return false;
        queue[(head+count++)%queue.size()]={key,generation,now};
        return true;
    }
    int pop(int64_t current,Clock::time_point now=Clock::now()) {
        std::lock_guard guard(lock);
        while (active && count) {
            auto event=queue[head];
            head=(head+1)%queue.size();
            --count;
            if (now-event.when>std::chrono::seconds(2)) continue;
            // Keep consecutive skips. Transport commands belong to the displayed track.
            if (event.generation==current || event.key==6 || event.key==7) return event.key;
        }
        return -1;
    }
};
