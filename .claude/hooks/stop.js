const { readInput, append, time } = require('./lib');
readInput(() => append(`\n**Task finished (${time()})**\n`));
