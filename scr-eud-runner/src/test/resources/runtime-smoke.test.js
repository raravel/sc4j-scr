function* test(t) {
    yield t.wait(10);
    t.shot("start");
}
