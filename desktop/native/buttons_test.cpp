#include "buttons.h"
#include <cassert>
#include <thread>

int main() {
    Buttons queue;
    auto session=queue.start();
    queue.track(42);
    for (int i=0;i<64;++i) assert(queue.push(session,i%2 ? 7 : 6));
    assert(!queue.push(session,2)); // Full: preserve the order of admitted events.
    for (int i=0;i<64;++i) assert(queue.pop(42+i)==(i%2 ? 7 : 6));
    assert(queue.pop(42)==-1);
    for (int i=0;i<50;++i) {
        assert(queue.push(session,1));
        assert(queue.push(session,0));
        assert(queue.pop(42)==1 && queue.pop(42)==0);
    }
    queue.push(session,0);
    queue.push(session,2);
    assert(queue.pop(43)==-1);
    queue.push(session,6,std::chrono::steady_clock::now()-std::chrono::seconds(3));
    assert(queue.pop(42)==-1);
    queue.push(session,6);
    queue.stop();
    std::thread late([&]{assert(!queue.push(session,0));});
    late.join();
    assert(queue.pop(42)==-1);
    auto next=queue.start();
    queue.track(42);
    assert(!queue.push(session,7));
    assert(queue.push(next,7) && queue.pop(42)==7);
}
