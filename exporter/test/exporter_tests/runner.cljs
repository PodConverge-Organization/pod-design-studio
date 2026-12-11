(ns exporter-tests.runner
  (:require
   [cljs.test :as t]
   [exporter-tests.geometry-test]))

(defmethod t/report [:cljs.test/default :end-run-tests] [result]
  (.exit js/process (if (t/successful? result) 0 1)))

(defn main []
  (t/run-tests 'exporter-tests.geometry-test))
