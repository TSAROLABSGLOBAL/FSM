module.exports = function (api) {
    api.cache(true);
    return {
        presets: [
            [
                'babel-preset-expo',
                {
                    // Disable auto-injection of react-native-reanimated Babel plugin.
                    // Reanimated v4 requires react-native-worklets-core which isn't
                    // installed. We don't use Reanimated directly in this project.
                    reanimated: false,
                },
            ],
        ],
    };
};
