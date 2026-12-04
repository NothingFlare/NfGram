//! Rust replacement for `TMessagesProj/jni/genann.c`.
//!
//! Exports the exact `extern "C"` ABI defined in `genann.h`, using `malloc`/`free`
//! for the contiguous `genann` + weights/output/delta buffer so C/C++ callers
//! can freely inspect `ann->weight` or call `genann_free` without ABI mismatch.

#![allow(non_camel_case_types, non_snake_case, dead_code)]

#[cfg(not(windows))]
use std::os::raw::c_char;
use std::os::raw::{c_double, c_int, c_void};
use std::sync::OnceLock;

const LOOKUP_SIZE: usize = 4096;

pub type genann_actfun = Option<unsafe extern "C" fn(c_double) -> c_double>;

#[repr(C)]
pub struct genann {
    pub inputs: c_int,
    pub hidden_layers: c_int,
    pub hidden: c_int,
    pub outputs: c_int,
    pub activation_hidden: genann_actfun,
    pub activation_output: genann_actfun,
    pub total_weights: c_int,
    pub total_neurons: c_int,
    pub weight: *mut c_double,
    pub output: *mut c_double,
    pub delta: *mut c_double,
}

extern "C" {
    fn malloc(size: usize) -> *mut c_void;
    fn free(ptr: *mut c_void);
    fn rand() -> c_int;
    #[cfg(not(windows))]
    fn fscanf(stream: *mut c_void, format: *const c_char, ...) -> c_int;
    #[cfg(not(windows))]
    fn fprintf(stream: *mut c_void, format: *const c_char, ...) -> c_int;
}

#[cfg(target_os = "windows")]
const RAND_MAX: f64 = 32767.0;
#[cfg(not(target_os = "windows"))]
const RAND_MAX: f64 = 2147483647.0;

static SIGMOID_LOOKUP: OnceLock<[f64; LOOKUP_SIZE]> = OnceLock::new();

#[no_mangle]
pub unsafe extern "C" fn genann_act_sigmoid(a: c_double) -> c_double {
    if a < -45.0 {
        return 0.0;
    }
    if a > 45.0 {
        return 1.0;
    }
    1.0 / (1.0 + (-a).exp())
}

#[no_mangle]
pub unsafe extern "C" fn genann_act_sigmoid_cached(a: c_double) -> c_double {
    const MIN: f64 = -15.0;
    const MAX: f64 = 15.0;
    let interval = (MAX - MIN) / (LOOKUP_SIZE as f64);
    let lookup = SIGMOID_LOOKUP.get_or_init(|| {
        let mut table = [0.0f64; LOOKUP_SIZE];
        for (i, slot) in table.iter_mut().enumerate() {
            *slot = genann_act_sigmoid(MIN + interval * (i as f64));
        }
        table
    });

    let i = ((a - MIN) / interval + 0.5) as isize;
    if i <= 0 {
        lookup[0]
    } else if (i as usize) >= LOOKUP_SIZE {
        lookup[LOOKUP_SIZE - 1]
    } else {
        lookup[i as usize]
    }
}

#[no_mangle]
pub unsafe extern "C" fn genann_act_threshold(a: c_double) -> c_double {
    if a > 0.0 {
        1.0
    } else {
        0.0
    }
}

#[no_mangle]
pub unsafe extern "C" fn genann_act_linear(a: c_double) -> c_double {
    a
}

#[no_mangle]
pub unsafe extern "C" fn genann_init(
    inputs: c_int,
    hidden_layers: c_int,
    hidden: c_int,
    outputs: c_int,
) -> *mut genann {
    if hidden_layers < 0 || inputs < 1 || outputs < 1 || (hidden_layers > 0 && hidden < 1) {
        return std::ptr::null_mut();
    }

    let hidden_weights = if hidden_layers > 0 {
        (inputs + 1) * hidden + (hidden_layers - 1) * (hidden + 1) * hidden
    } else {
        0
    };
    let output_weights = (if hidden_layers > 0 { hidden + 1 } else { inputs + 1 }) * outputs;
    let total_weights = hidden_weights + output_weights;
    let total_neurons = inputs + hidden * hidden_layers + outputs;

    let extra_doubles = (total_weights + total_neurons + (total_neurons - inputs)) as usize;
    let size = std::mem::size_of::<genann>() + std::mem::size_of::<c_double>() * extra_doubles;
    let ret = malloc(size) as *mut genann;
    if ret.is_null() {
        return std::ptr::null_mut();
    }

    (*ret).inputs = inputs;
    (*ret).hidden_layers = hidden_layers;
    (*ret).hidden = hidden;
    (*ret).outputs = outputs;
    (*ret).total_weights = total_weights;
    (*ret).total_neurons = total_neurons;

    let weight_ptr = (ret as *mut u8).add(std::mem::size_of::<genann>()) as *mut c_double;
    let output_ptr = weight_ptr.add(total_weights as usize);
    let delta_ptr = output_ptr.add(total_neurons as usize);

    (*ret).weight = weight_ptr;
    (*ret).output = output_ptr;
    (*ret).delta = delta_ptr;

    genann_randomize(ret);

    (*ret).activation_hidden = Some(genann_act_sigmoid_cached);
    (*ret).activation_output = Some(genann_act_sigmoid_cached);

    ret
}

#[cfg(not(windows))]
#[no_mangle]
pub unsafe extern "C" fn genann_read(in_file: *mut c_void) -> *mut genann {
    let mut inputs: c_int = 0;
    let mut hidden_layers: c_int = 0;
    let mut hidden: c_int = 0;
    let mut outputs: c_int = 0;
    let fmt_hdr = b"%d %d %d %d\0";
    fscanf(
        in_file,
        fmt_hdr.as_ptr() as *const c_char,
        &mut inputs,
        &mut hidden_layers,
        &mut hidden,
        &mut outputs,
    );

    let ann = genann_init(inputs, hidden_layers, hidden, outputs);
    if ann.is_null() {
        return std::ptr::null_mut();
    }
    let fmt_w = b" %le\0";
    for i in 0..((*ann).total_weights as usize) {
        fscanf(
            in_file,
            fmt_w.as_ptr() as *const c_char,
            (*ann).weight.add(i),
        );
    }
    ann
}

#[no_mangle]
pub unsafe extern "C" fn genann_copy(ann: *const genann) -> *mut genann {
    if ann.is_null() {
        return std::ptr::null_mut();
    }
    let a = &*ann;
    let extra_doubles = (a.total_weights + a.total_neurons + (a.total_neurons - a.inputs)) as usize;
    let size = std::mem::size_of::<genann>() + std::mem::size_of::<c_double>() * extra_doubles;
    let ret = malloc(size) as *mut genann;
    if ret.is_null() {
        return std::ptr::null_mut();
    }

    std::ptr::copy_nonoverlapping(ann as *const u8, ret as *mut u8, size);

    let weight_ptr = (ret as *mut u8).add(std::mem::size_of::<genann>()) as *mut c_double;
    let output_ptr = weight_ptr.add(a.total_weights as usize);
    let delta_ptr = output_ptr.add(a.total_neurons as usize);
    (*ret).weight = weight_ptr;
    (*ret).output = output_ptr;
    (*ret).delta = delta_ptr;

    ret
}

#[no_mangle]
pub unsafe extern "C" fn genann_randomize(ann: *mut genann) {
    if ann.is_null() {
        return;
    }
    let total = (*ann).total_weights as usize;
    for i in 0..total {
        let r = (rand() as f64) / RAND_MAX;
        *(*ann).weight.add(i) = r - 0.5;
    }
}

#[no_mangle]
pub unsafe extern "C" fn genann_free(ann: *mut genann) {
    free(ann as *mut c_void);
}

#[no_mangle]
pub unsafe extern "C" fn genann_run(
    ann: *const genann,
    inputs: *const c_double,
) -> *const c_double {
    let a = &*ann;
    let mut w = a.weight as *const c_double;
    let mut o = a.output.add(a.inputs as usize);
    let mut i = a.output as *const c_double;

    std::ptr::copy_nonoverlapping(inputs, a.output, a.inputs as usize);

    let act = a.activation_hidden.unwrap_or(genann_act_sigmoid_cached);
    let acto = a.activation_output.unwrap_or(genann_act_sigmoid_cached);

    for h in 0..a.hidden_layers {
        let prev_size = if h == 0 { a.inputs } else { a.hidden };
        for _ in 0..a.hidden {
            let mut sum = 0.0;
            for k in 0..=(prev_size as usize) {
                let w_val = *w;
                w = w.add(1);
                if k == 0 {
                    sum += w_val * -1.0;
                } else {
                    sum += w_val * *i.add(k - 1);
                }
            }
            *o = act(sum);
            o = o.add(1);
        }
        i = i.add(prev_size as usize);
    }

    let ret = o as *const c_double;
    let last_size = if a.hidden_layers > 0 {
        a.hidden
    } else {
        a.inputs
    };
    for _ in 0..a.outputs {
        let mut sum = 0.0;
        for k in 0..=(last_size as usize) {
            let w_val = *w;
            w = w.add(1);
            if k == 0 {
                sum += w_val * -1.0;
            } else {
                sum += w_val * *i.add(k - 1);
            }
        }
        *o = acto(sum);
        o = o.add(1);
    }

    debug_assert_eq!(w.offset_from(a.weight), a.total_weights as isize);
    debug_assert_eq!(o.offset_from(a.output), a.total_neurons as isize);

    ret
}

#[no_mangle]
pub unsafe extern "C" fn genann_train(
    ann: *const genann,
    inputs: *const c_double,
    desired_outputs: *const c_double,
    learning_rate: c_double,
) {
    genann_run(ann, inputs);
    let a = &*ann;

    // 1. Output layer deltas
    {
        let mut o = a
            .output
            .add((a.inputs + a.hidden * a.hidden_layers) as usize)
            as *const c_double;
        let mut d = a.delta.add((a.hidden * a.hidden_layers) as usize);
        let mut t = desired_outputs;

        let is_linear = a
            .activation_output
            .map_or(false, |f| f as usize == genann_act_linear as *const () as usize);
        if is_linear {
            for _ in 0..a.outputs {
                *d = *t - *o;
                d = d.add(1);
                t = t.add(1);
                o = o.add(1);
            }
        } else {
            for _ in 0..a.outputs {
                *d = (*t - *o) * *o * (1.0 - *o);
                d = d.add(1);
                o = o.add(1);
                t = t.add(1);
            }
        }
    }

    // 2. Hidden layer deltas
    for h in (0..a.hidden_layers).rev() {
        let mut o = a.output.add((a.inputs + h * a.hidden) as usize) as *const c_double;
        let mut d = a.delta.add((h * a.hidden) as usize);
        let dd = a.delta.add(((h + 1) * a.hidden) as usize) as *const c_double;
        let ww = a
            .weight
            .add(((a.inputs + 1) * a.hidden + (a.hidden + 1) * a.hidden * h) as usize)
            as *const c_double;

        let next_count = if h == a.hidden_layers - 1 {
            a.outputs
        } else {
            a.hidden
        };
        for j in 0..a.hidden {
            let mut delta = 0.0;
            for k in 0..next_count {
                let forward_delta = *dd.add(k as usize);
                let windex = (k * (a.hidden + 1) + (j + 1)) as usize;
                let forward_weight = *ww.add(windex);
                delta += forward_delta * forward_weight;
            }
            *d = *o * (1.0 - *o) * delta;
            d = d.add(1);
            o = o.add(1);
        }
    }

    // 3. Train output weights
    {
        let mut d = a.delta.add((a.hidden * a.hidden_layers) as usize) as *const c_double;
        let mut w = a.weight.add(if a.hidden_layers > 0 {
            ((a.inputs + 1) * a.hidden + (a.hidden + 1) * a.hidden * (a.hidden_layers - 1))
                as usize
        } else {
            0
        });
        let i = a.output.add(if a.hidden_layers > 0 {
            (a.inputs + a.hidden * (a.hidden_layers - 1)) as usize
        } else {
            0
        }) as *const c_double;

        let prev_size = if a.hidden_layers > 0 {
            a.hidden
        } else {
            a.inputs
        };
        for _ in 0..a.outputs {
            for k in 0..=(prev_size as usize) {
                if k == 0 {
                    *w += *d * learning_rate * -1.0;
                } else {
                    *w += *d * learning_rate * *i.add(k - 1);
                }
                w = w.add(1);
            }
            d = d.add(1);
        }
        debug_assert_eq!(w.offset_from(a.weight), a.total_weights as isize);
    }

    // 4. Train hidden layer weights
    for h in (0..a.hidden_layers).rev() {
        let mut d = a.delta.add((h * a.hidden) as usize) as *const c_double;
        let i = a.output.add(if h > 0 {
            (a.inputs + a.hidden * (h - 1)) as usize
        } else {
            0
        }) as *const c_double;
        let mut w = a.weight.add(if h > 0 {
            ((a.inputs + 1) * a.hidden + (a.hidden + 1) * a.hidden * (h - 1)) as usize
        } else {
            0
        });

        let prev_size = if h == 0 { a.inputs } else { a.hidden };
        for _ in 0..a.hidden {
            for k in 0..=(prev_size as usize) {
                if k == 0 {
                    *w += *d * learning_rate * -1.0;
                } else {
                    *w += *d * learning_rate * *i.add(k - 1);
                }
                w = w.add(1);
            }
            d = d.add(1);
        }
    }
}

#[cfg(not(windows))]
#[no_mangle]
pub unsafe extern "C" fn genann_write(ann: *const genann, out_file: *mut c_void) {
    let a = &*ann;
    let fmt_hdr = b"%d %d %d %d\0";
    fprintf(
        out_file,
        fmt_hdr.as_ptr() as *const c_char,
        a.inputs,
        a.hidden_layers,
        a.hidden,
        a.outputs,
    );
    let fmt_w = b" %.20e\0";
    for i in 0..(a.total_weights as usize) {
        fprintf(out_file, fmt_w.as_ptr() as *const c_char, *a.weight.add(i));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn genann_xor_trains_and_converges() {
        unsafe {
            let ann = genann_init(2, 1, 2, 1);
            assert!(!ann.is_null());

            let inputs = [[0.0, 0.0], [0.0, 1.0], [1.0, 0.0], [1.0, 1.0]];
            let outputs = [0.0, 1.0, 1.0, 0.0];

            for _ in 0..5000 {
                for idx in 0..4 {
                    genann_train(ann, inputs[idx].as_ptr(), &outputs[idx], 3.0);
                }
            }

            let y00 = *genann_run(ann, inputs[0].as_ptr());
            let y01 = *genann_run(ann, inputs[1].as_ptr());
            let y10 = *genann_run(ann, inputs[2].as_ptr());
            let y11 = *genann_run(ann, inputs[3].as_ptr());

            assert!(y00 < 0.25, "expected 0^0 < 0.25, got {y00}");
            assert!(y01 > 0.75, "expected 0^1 > 0.75, got {y01}");
            assert!(y10 > 0.75, "expected 1^0 > 0.75, got {y10}");
            assert!(y11 < 0.25, "expected 1^1 < 0.25, got {y11}");

            let copy = genann_copy(ann);
            assert!(!copy.is_null());
            assert!(((*genann_run(copy, inputs[1].as_ptr())) - y01).abs() < 1e-12);

            genann_free(copy);
            genann_free(ann);
        }
    }
}
