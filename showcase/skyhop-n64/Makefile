BUILD_DIR=build
include $(N64_INST)/include/n64.mk
N64_CFLAGS += -O2 -Wno-unused
all: skyhop.z64
$(BUILD_DIR)/skyhop.elf: $(BUILD_DIR)/stub.o $(BUILD_DIR)/main.o
skyhop.z64: N64_ROM_TITLE="Sky Hop Party"
clean:
	rm -rf $(BUILD_DIR) skyhop.z64
-include $(wildcard $(BUILD_DIR)/*.d)
.PHONY: all clean
